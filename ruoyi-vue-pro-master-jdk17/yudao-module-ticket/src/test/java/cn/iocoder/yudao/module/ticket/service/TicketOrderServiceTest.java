package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderCreateReqDTO;
import cn.iocoder.yudao.module.pay.dal.dataobject.app.PayAppDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.order.PayOrderDO;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.aop.framework.ProxyFactory;
import org.aopalliance.intercept.MethodInterceptor;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.sql.Timestamp;
import java.sql.ResultSet;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import org.springframework.jdbc.core.RowMapper;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TicketOrderServiceTest {
    private static final String APP="wx1111111111111111", OTHER="wx2222222222222222";
    private TicketStore db;
    private TicketOrderService service;
    private PayOrderService pay;
    private TransactionTemplate tx;
    private Map<Long,PayOrderDO> payments;
    private TicketCatalogService catalog;

    @BeforeEach void setup() {
        TenantContextHolder.setTenantId(1L);
        var source=new JdbcDataSource();
        source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");
        new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(source);
        // Connector/J returns MySQL DATETIME as LocalDateTime. Emulate that contract
        // over real H2 SQL so calendars, checkout and expiry share production row types.
        var jdbc=new JdbcTemplate(source) {
            @Override public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
                return super.query(sql,(rs,index) -> {
                    ResultSet mysql=(ResultSet)Proxy.newProxyInstance(ResultSet.class.getClassLoader(),new Class<?>[]{ResultSet.class},(proxy,method,values) -> {
                        try {
                            Object value=method.invoke(rs,values);
                            return method.getName().equals("getObject") && value instanceof Timestamp timestamp
                                    ? timestamp.toLocalDateTime() : value;
                        } catch(InvocationTargetException error) { throw error.getCause(); }
                    });
                    return mapper.mapRow(mysql,index);
                },args);
            }
        };
        var target=new TicketStore(jdbc); ReflectionTestUtils.setField(target,"platformTenant",1L);
        // Production @Repository beans are class proxies. Direct field access on
        // such a proxy reads its uninitialized field, bypassing the real target.
        var proxyFactory=new ProxyFactory(target); proxyFactory.setProxyTargetClass(true);
        proxyFactory.addAdvice((MethodInterceptor) invocation -> invocation.proceed());
        db=(TicketStore)proxyFactory.getProxy();
        tx=new TransactionTemplate(new DataSourceTransactionManager(source));
        pay=mock(PayOrderService.class);
        var apps=mock(PayAppService.class); var channels=mock(PayChannelService.class);
        when(apps.validPayApp("app1")).thenReturn(new PayAppDO().setId(10L));
        var config=mock(WxPayClientConfig.class);
        when(config.getCredentialRef()).thenReturn(null); // legacy direct credentials, not a managed tenant reference
        when(config.getAppId()).thenReturn(APP); when(config.getMchId()).thenReturn("mch1");
        when(channels.validPayChannel(10L,"wx_lite")).thenReturn(new PayChannelDO().setId(100L).setConfig(config));
        payments=new ConcurrentHashMap<>(); var sequence=new AtomicLong(1000);
        when(pay.createOrder(any())).thenAnswer(invocation -> {
            PayOrderCreateReqDTO req=invocation.getArgument(0);
            long id=sequence.incrementAndGet();
            payments.put(id,new PayOrderDO().setId(id).setMerchantOrderId(req.getMerchantOrderId()).setUserId(req.getUserId())
                    .setUserType(req.getUserType()).setPrice(req.getPrice()).setStatus(0).setChannelId(100L));
            return id;
        });
        when(pay.getOrder(anyLong())).thenAnswer(invocation -> payments.get(invocation.getArgument(0)));
        service=new TicketOrderService(db,pay,apps,channels); ReflectionTestUtils.setField(service,"merchantId","mch1");
        catalog=new TicketCatalogService(db,mock(TicketPaymentBinding.class));
        jdbc.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,enabled) VALUES(1,1,'A',?,'QGQ_WX_SECRET_A','app1',true),(2,1,'B',?,'QGQ_WX_SECRET_B','app2',true)",APP,OTHER);
        jdbc.update("INSERT INTO ticket_product(id,tenant_id,channel_id,name,description,session_label,price,stock,enabled) VALUES(1,1,1,'票A','现场取票','19:30',12345,5,true),(2,1,2,'票B','现场取票','20:30',100,5,true)");
        for(int i=1;i<=24;i++) jdbc.update("INSERT INTO ticket_identity(id,tenant_id,channel_id,openid) VALUES(?,?,?,?)",i,1,i==24?2:1,"openid"+i);
    }
    @AfterEach void cleanup() { TenantContextHolder.clear(); }
    private TicketRequests.CreateOrder req(long product,String key) { return new TicketRequests.CreateOrder(APP,product,1,key,"PHONE","123456"); }
    private Map<String,Object> create(long buyer,String key) { return tx.execute(s -> service.create(buyer,req(1,key),"127.0.0.1")); }
    private long held() { return number(db.one("SELECT held FROM ticket_product WHERE id=1"),"held"); }
    private String id(Map<String,Object> order) { return string(order,"id"); }
    @Test void savedModeAppliesToNewOrdersImmediatelyAndNeverConvertsOldTestOrders() {
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        var settings=mock(TicketPaymentSettingsService.class);when(settings.merchantId(anyString())).thenReturn("mch1");when(settings.isSimulated()).thenReturn(true);ReflectionTestUtils.setField(service,"paymentSettings",settings);
        var test=create(1,"simulation_before_enable");assertEquals(true,test.get("simulatedPayment"));verify(pay,never()).createOrder(any());
        when(settings.isSimulated()).thenReturn(false);
        var real=create(1,"real_after_enable");assertEquals(false,real.get("simulatedPayment"));assertEquals(100,number(db.one("SELECT pay_channel_id FROM ticket_order WHERE id=?",id(real)),"payChannelId"));verify(pay,times(1)).createOrder(any());
        assertEquals(true,service.get(APP,1,id(test)).get("simulatedPayment"));
        assertThrows(RuntimeException.class,()->tx.execute(t->service.submit(APP,1,id(test),"127.0.0.1")));
        assertEquals("WAITING",service.get(APP,1,id(test)).get("status"));
    }

    @Test void sameRequestIsIdempotentAndPriceComesFromDatabase() {
        var first=create(1,"request_1234567890"); var again=create(1,"request_1234567890");
        assertEquals(id(first),id(again)); assertEquals(1,held()); assertEquals(12345,number(first,"amount"));
        verify(pay,times(1)).createOrder(any());
        assertThrows(RuntimeException.class,() -> tx.execute(s -> service.create(1L,new TicketRequests.CreateOrder(APP,1L,2,"request_1234567890","PHONE","123456"),"ip")));
    }
    @Test void cannotReadAnotherBuyerOrAnotherAppOrBuyAnotherAppsProduct() {
        var o=create(1,"request_1234567890");
        assertThrows(RuntimeException.class,() -> service.get(APP,2,id(o)));
        assertThrows(RuntimeException.class,() -> service.get(OTHER,1,id(o)));
        assertThrows(RuntimeException.class,() -> tx.execute(s -> service.create(1L,req(2,"request_abcdefghij"),"ip")));
    }
    @Test void missingOrDifferentTenantFailsClosed() {
        TenantContextHolder.clear(); assertThrows(RuntimeException.class,() -> catalog.catalog(APP));
        TenantContextHolder.setTenantId(2L); assertThrows(RuntimeException.class,() -> catalog.channels());
    }
    @Test void concurrentPurchasesCannotOversell() throws Exception {
        var pool=Executors.newFixedThreadPool(8); var start=new CountDownLatch(1);
        try {
            List<Future<Boolean>> futures=new ArrayList<>();
            for(int i=1;i<=20;i++) {
                final long buyer=i;
                futures.add(pool.submit(() -> {
                    start.await(); TenantContextHolder.setTenantId(1L);
                    try { create(buyer,"request_concurrent_"+buyer); return true; }
                    catch(RuntimeException expected) { return false; }
                    finally { TenantContextHolder.clear(); }
                }));
            }
            start.countDown(); int successes=0;
            for(var future:futures) if(future.get(20,TimeUnit.SECONDS)) successes++;
            assertEquals(5,successes); assertEquals(5,held());
            assertEquals(5,number(db.one("SELECT COUNT(*) AS count FROM ticket_order"),"count"));
        } finally { pool.shutdownNow(); }
    }
    @Test void paymentFailureRollsBackOrderAndStock() {
        doThrow(new IllegalStateException("gateway unavailable")).when(pay).createOrder(any());
        assertThrows(RuntimeException.class,() -> create(1,"request_1234567890"));
        assertEquals(0,held()); assertTrue(db.list("SELECT id FROM ticket_order").isEmpty());
    }
    private void paid(String id) {
        long payId=number(db.one("SELECT pay_order_id FROM ticket_order WHERE id=?",id),"payOrderId");
        payments.get(payId).setStatus(10).setSuccessTime(java.time.LocalDateTime.now());
        tx.executeWithoutResult(s -> service.sync(id,payId));
    }
    @Test void paidNotifyIsIdempotentAndCannotUseWrongPayment() {
        var o=create(1,"request_1234567890");
        assertThrows(RuntimeException.class,() -> tx.executeWithoutResult(s -> service.sync(id(o),99999L)));
        paid(id(o)); tx.executeWithoutResult(s -> service.sync(id(o),null));
        assertEquals("PAID",service.get(APP,1,id(o)).get("status")); assertEquals(0,held());
        assertEquals(1,number(db.one("SELECT sold FROM ticket_product WHERE id=1"),"sold"));
    }
    @Test void ambiguousCloseKeepsStockUntilConfirmedClosed() {
        var o=create(1,"request_1234567890");
        db.update("UPDATE ticket_order SET expires_at=DATEADD('MINUTE',-1,CURRENT_TIMESTAMP) WHERE id=?",id(o));
        tx.executeWithoutResult(s -> service.sync(id(o),null)); assertEquals(1,held());
        payments.values().forEach(p -> p.setStatus(30));
        tx.executeWithoutResult(s -> service.sync(id(o),null)); assertEquals(0,held());
        assertEquals("CLOSED",service.get(APP,1,id(o)).get("status"));
    }
    @Test void unpaidCannotPickupAndConcurrentPickupOnlySucceedsOnce() throws Exception {
        var o=create(1,"request_1234567890");
        assertThrows(RuntimeException.class,() -> tx.executeWithoutResult(s -> service.pickup(id(o),8)));
        paid(id(o)); var pool=Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> action=() -> { TenantContextHolder.setTenantId(1L); try { tx.executeWithoutResult(s -> service.pickup(id(o),8)); return true; } catch(RuntimeException e) { return false; } finally { TenantContextHolder.clear(); } };
            var a=pool.submit(action); var b=pool.submit(action);
            assertNotEquals(a.get(),b.get());
            assertEquals(1,number(db.one("SELECT COUNT(*) AS count FROM ticket_pickup_log"),"count"));
        } finally { pool.shutdownNow(); }
    }
    @Test void duplicateSuffixReturnsEveryOrderForManualDisambiguation() {
        create(1,"request_1234567890"); create(2,"request_abcdefghij");
        assertEquals(2,service.adminOrders(null,"123456","PHONE",1).size());
    }
    @Test void accountSummaryAndFiltersOnlySeeCurrentBuyersOrders() {
        var waiting=create(1,"request_waiting_123");
        var ready=create(1,"request_ready_12345"); paid(id(ready));
        var picked=create(1,"request_picked_1234"); paid(id(picked));
        tx.executeWithoutResult(s -> service.pickup(id(picked),8));
        var ended=TicketScheduleService.now().minusHours(3);
        db.update("UPDATE ticket_order SET performance_date=?,session_time=? WHERE id=?",java.sql.Date.valueOf(ended.toLocalDate()),ended.toLocalTime().withSecond(0).withNano(0).toString(),id(picked));
        var closed=create(1,"request_closed_1234");
        db.update("UPDATE ticket_order SET status='CLOSED' WHERE id=?",id(closed));
        create(2,"request_other_12345");
        var counts=service.summary(APP,1);
        assertEquals(4,number(counts,"total"));
        for(String key:List.of("waiting","ready","picked","closed")) assertEquals(1,number(counts,key));
        assertEquals(id(waiting),id(service.mine(APP,1,1,"WAITING","").get(0)));
        assertEquals(id(ready),id(service.mine(APP,1,1,"READY","").get(0)));
        assertEquals(id(picked),id(service.mine(APP,1,1,"PICKED","").get(0)));
        assertEquals(id(closed),id(service.mine(APP,1,1,"CLOSED","").get(0)));
        assertEquals(4,service.mine(APP,1,1,"ALL","票A").size());
        assertEquals(1,service.mine(APP,1,1,"ALL",id(ready)).size());
        assertTrue(service.mine(APP,1,1,"ALL","' OR 1=1 --").isEmpty());
        assertTrue(service.mine(APP,1,1,"ALL","%").isEmpty());
        assertEquals(0,number(service.summary(APP,3),"total"));
        assertThrows(RuntimeException.class,() -> service.summary(OTHER,1));
        assertThrows(RuntimeException.class,() -> service.mine(APP,1,1,"INVALID",""));
        assertThrows(RuntimeException.class,() -> service.mine(APP,1,1,"ALL","a".repeat(81)));
    }
    @Test void invalidPickupInformationNeverCreatesPaymentOrReservesStock() {
        String[][] invalid = {{"PHONE","12345X"},{"PHONE","12345"},{"PHONE","1234567"},
                {"PHONE","１２３４５６"},{"ID","12X456"},{"ID","123456789012345678"},
                {"OTHER","123456"},{"ID",null},{null,"123456"}};
        for (String[] input : invalid) {
            assertThrows(RuntimeException.class, () -> tx.execute(s -> service.create(1L,
                    new TicketRequests.CreateOrder(APP,1L,1,"request_invalid_123",input[0],input[1]),"ip")));
        }
        assertEquals(0,held()); assertTrue(db.list("SELECT id FROM ticket_order").isEmpty());
        verify(pay,never()).createOrder(any());
    }
    @Test void idSuffixAcceptsLowercaseXAndRetryCannotChangePickupIdentity() {
        var request=new TicketRequests.CreateOrder(APP,1L,1,"request_id_12345678","ID","12345x");
        var order=tx.execute(s -> service.create(1L,request,"ip"));
        assertEquals("12345X",order.get("pickupSuffix"));
        assertEquals(id(order),id(tx.execute(s -> service.create(1L,request,"ip"))));
        assertThrows(RuntimeException.class, () -> tx.execute(s -> service.create(1L,
                new TicketRequests.CreateOrder(APP,1L,1,"request_id_12345678","PHONE","123456"),"ip")));
        assertEquals(1,held()); verify(pay,times(1)).createOrder(any());
    }
    @Test void phoneSuffixPreservesLeadingZerosAndDoesNotMatchIdType() {
        var order=tx.execute(s -> service.create(1L,
                new TicketRequests.CreateOrder(APP,1L,1,"request_zero_123456","PHONE","001234"),"ip"));
        assertEquals("001234",order.get("pickupSuffix"));
        assertEquals(1,service.adminOrders(null,"001234","PHONE",1).size());
        assertTrue(service.adminOrders(null,"001234","ID",1).isEmpty());
    }
    @Test void catalogDoesNotExposeSecretOrPaymentConfigAndInventoryCannotBeReducedBelowHolds() {
        String view=catalog.catalog(APP).toString();
        assertFalse(view.contains("secretEnv")); assertFalse(view.contains("payAppKey"));
        create(1,"request_1234567890");
        assertThrows(RuntimeException.class,() -> tx.execute(s -> catalog.saveProduct(new TicketRequests.Product(1L,1L,"票A","","说明","19:30",100,0,true))));
    }
    @Test void simulatedPaymentDoesNotCallGatewayAndRepeatedConfirmationConsumesStockOnce() {
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        ReflectionTestUtils.setField(service,"merchantId","");
        var order=create(1,"request_simulation_1");
        assertEquals(true,order.get("simulatedPayment"));
        assertEquals("WAITING",order.get("status")); assertEquals(1,held());
        assertNull(db.one("SELECT pay_order_id FROM ticket_order WHERE id=?",id(order)).get("payOrderId"));
        var result=tx.execute(s -> service.submit(APP,1,id(order),"127.0.0.1"));
        assertTrue(result.simulated()); assertEquals(10,result.status());
        assertEquals("PAID",service.get(APP,1,id(order)).get("status"));
        assertEquals(0,held());
        tx.execute(s -> service.submit(APP,1,id(order),"127.0.0.1"));
        tx.executeWithoutResult(s -> service.sync(id(order),null));
        assertEquals(1,number(db.one("SELECT sold FROM ticket_product WHERE id=1"),"sold"));
        tx.executeWithoutResult(s -> service.pickup(id(order),8));
        assertEquals(true,service.get(APP,1,id(order)).get("pickedUp"));
        verifyNoInteractions(pay);
    }
    @Test void simulationKeepsOwnershipChecksAndCannotBeUsedAfterModeIsDisabled() {
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        var order=create(1,"request_simulation_2");
        assertThrows(RuntimeException.class,() -> tx.execute(s -> service.submit(APP,2,id(order),"ip")));
        assertThrows(RuntimeException.class,() -> tx.execute(s -> service.submit(OTHER,1,id(order),"ip")));
        assertThrows(RuntimeException.class,() -> tx.executeWithoutResult(s -> service.sync(id(order),1000L)));
        ReflectionTestUtils.setField(service,"simulatedPayment",false);
        assertThrows(RuntimeException.class,() -> tx.execute(s -> service.submit(APP,1,id(order),"ip")));
        assertEquals("WAITING",service.get(APP,1,id(order)).get("status"));
        assertEquals(1,held()); verifyNoInteractions(pay);
    }
    @Test void expiredSimulationReleasesStockWithoutGatewayCallsOrAccidentalPayment() {
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        var order=create(1,"request_simulation_3");
        db.update("UPDATE ticket_order SET expires_at=DATEADD('MINUTE',-1,CURRENT_TIMESTAMP) WHERE id=?",id(order));
        assertThrows(RuntimeException.class,() -> tx.execute(s -> service.submit(APP,1,id(order),"ip")));
        tx.executeWithoutResult(s -> service.sync(id(order),null));
        tx.executeWithoutResult(s -> service.sync(id(order),null));
        assertEquals("CLOSED",service.get(APP,1,id(order)).get("status"));
        assertEquals(0,held()); verifyNoInteractions(pay);
    }
    @Test void enablingSimulationNeverConvertsAnExistingRealOrderIntoATestPayment() {
        var order=create(1,"request_real_12345");
        assertEquals(false,order.get("simulatedPayment"));
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        when(pay.submitOrder(any(),anyString())).thenReturn(new cn.iocoder.yudao.module.pay.controller.admin.order.vo.PayOrderSubmitRespVO().setStatus(0).setDisplayContent("real-parameters"));
        var result=tx.execute(s -> service.submit(APP,1,id(order),"ip"));
        assertFalse(result.simulated()); assertEquals("real-parameters",result.displayContent());
        assertEquals("WAITING",service.get(APP,1,id(order)).get("status"));
        verify(pay).submitOrder(any(),anyString());
    }

    private long futureSlot(long product,String time,int price,int stock) {
        db.update("UPDATE ticket_product SET scheduled=true,stock=0,unit='套',adult_count=1,discount_count=1,eligibility='凭有效优待证件',experience='手工体验' WHERE id=?",product);
        var date=TicketScheduleService.now().toLocalDate().plusDays(2);
        return db.insert("INSERT INTO ticket_schedule(tenant_id,channel_id,product_id,performance_date,session_time,price,stock,sale_end_at,enabled) VALUES(?,?,?,?,?,?,?,?,true)",
                1,product==2?2:1,product,java.sql.Date.valueOf(date),time,price,stock,java.sql.Timestamp.valueOf(date.atTime(java.time.LocalTime.parse(time)).minusMinutes(30)));
    }
    private Map<String,Object> scheduledOrder(long buyer,long slot,String key) {
        return tx.execute(s -> service.create(buyer,new TicketRequests.CreateOrder(APP,1L,1,key,"PHONE","001234",slot),"ip"));
    }
    @Test void scheduledPurchaseUsesTheChosenSlotPriceAndSnapshotsThePackage() {
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        long slot=futureSlot(1,"16:00",26000,5);
        var order=scheduledOrder(1,slot,"request_schedule_01");
        assertEquals(26000,number(order,"amount")); assertEquals(slot,number(order,"scheduleId"));
        assertEquals("16:00",order.get("sessionTime")); assertEquals("套",order.get("unit"));
        assertEquals("凭有效优待证件",order.get("eligibility")); assertEquals(1,number(order,"discountCount"));
        assertTrue(string(order,"sessionLabel").contains("16:00"));
        assertEquals(0,held()); assertEquals(1,number(db.one("SELECT held FROM ticket_schedule WHERE id=?",slot),"held"));
        db.update("UPDATE ticket_schedule SET price=63900 WHERE id=?",slot);
        db.update("UPDATE ticket_product SET name='改名',unit='张',eligibility='新规则',experience='新体验' WHERE id=1");
        var saved=service.get(APP,1,id(order)); assertEquals(26000,number(saved,"amount"));
        assertEquals("票A",saved.get("productName")); assertEquals("套",saved.get("unit")); assertEquals("手工体验",saved.get("experience"));
        tx.execute(s -> service.submit(APP,1,id(order),"ip")); tx.execute(s -> service.submit(APP,1,id(order),"ip"));
        var inventory=db.one("SELECT held,sold FROM ticket_schedule WHERE id=?",slot);
        assertEquals(0,number(inventory,"held")); assertEquals(1,number(inventory,"sold")); verifyNoInteractions(pay);
    }
    @Test void scheduledOrdersCannotOmitChangeOrBorrowAnotherAppsSlot() {
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        long slot=futureSlot(1,"16:00",26000,5), otherSlot=futureSlot(2,"19:30",100,5);
        assertThrows(RuntimeException.class,() -> create(1,"request_missing_slot"));
        assertThrows(RuntimeException.class,() -> scheduledOrder(1,otherSlot,"request_wrong_slot"));
        var order=scheduledOrder(1,slot,"request_retry_slot");
        assertEquals(id(order),id(scheduledOrder(1,slot,"request_retry_slot")));
        long later=futureSlot(1,"19:30",63900,5);
        assertThrows(RuntimeException.class,() -> scheduledOrder(1,later,"request_retry_slot"));
        db.update("UPDATE ticket_schedule SET enabled=false WHERE id=?",later);
        assertThrows(RuntimeException.class,() -> scheduledOrder(1,later,"request_disabled_1"));
        db.update("UPDATE ticket_schedule SET sale_end_at=?,enabled=true WHERE id=?",Timestamp.valueOf(TicketScheduleService.now().minusMinutes(1)),later);
        assertThrows(RuntimeException.class,() -> scheduledOrder(1,later,"request_cutoff_123"));
        assertEquals(1,number(db.one("SELECT COUNT(*) AS n FROM ticket_order"),"n"));
    }
    @Test void expiredScheduledOrderReleasesOnlyItsOwnSlotAndDoesNotSellTwice() {
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        long first=futureSlot(1,"16:00",26000,5), second=futureSlot(1,"19:30",63900,5);
        var a=scheduledOrder(1,first,"request_first_slot"); var b=scheduledOrder(2,second,"request_second_slot");
        db.update("UPDATE ticket_order SET expires_at=? WHERE id=?",Timestamp.valueOf(TicketScheduleService.now().minusMinutes(1)),id(a));
        tx.executeWithoutResult(s -> service.sync(id(a),null)); tx.executeWithoutResult(s -> service.sync(id(a),null));
        assertEquals("CLOSED",service.get(APP,1,id(a)).get("status"));
        assertEquals(0,number(db.one("SELECT held FROM ticket_schedule WHERE id=?",first),"held"));
        assertEquals(1,number(db.one("SELECT held FROM ticket_schedule WHERE id=?",second),"held"));
        tx.execute(s -> service.submit(APP,2,id(b),"ip"));
        assertEquals(1,number(db.one("SELECT sold FROM ticket_schedule WHERE id=?",second),"sold")); verifyNoInteractions(pay);
    }
    @Test void concurrentScheduledPurchasesNeverExceedSlotStock() throws Exception {
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        long slot=futureSlot(1,"16:00",26000,5);
        var pool=Executors.newFixedThreadPool(10); var futures=new ArrayList<Future<Boolean>>();
        try {
            for(int i=1;i<=20;i++) { final int buyer=i; futures.add(pool.submit(() -> {
                TenantContextHolder.setTenantId(1L);
                try { scheduledOrder(buyer,slot,"request_parallel_"+buyer); return true; }
                catch(RuntimeException expected) { return false; }
                finally { TenantContextHolder.clear(); }
            })); }
            int successes=0; for(var f:futures) if(f.get(15,TimeUnit.SECONDS)) successes++;
            assertEquals(5,successes); assertEquals(5,number(db.one("SELECT held FROM ticket_schedule WHERE id=?",slot),"held")); assertEquals(0,held());
        } finally { pool.shutdownNow(); }
    }
    @Test void batchCalendarCanCreateSkipOverwriteAndStopWithoutChangingPaidOrders() {
        ReflectionTestUtils.setField(service,"simulatedPayment",true);
        long slot=futureSlot(1,"16:00",26000,5);
        var order=scheduledOrder(1,slot,"request_batch_slot");
        var schedules=new TicketScheduleService(db); String date=TicketScheduleService.now().toLocalDate().plusDays(2).toString();
        var weekdays=List.of(1,2,3,4,5,6,7);
        var skipped=tx.execute(s -> schedules.saveBatch(new TicketRequests.ScheduleBatch(1L,1L,date,date,List.of("16:00","19:30"),weekdays,63900,10,30,true,false)));
        assertEquals(1,skipped.get("created")); assertEquals(1,skipped.get("skipped"));
        assertEquals(26000,number(db.one("SELECT price FROM ticket_schedule WHERE id=?",slot),"price"));
        assertThrows(RuntimeException.class,() -> tx.execute(s -> schedules.saveBatch(new TicketRequests.ScheduleBatch(1L,1L,date,date,List.of("16:00"),weekdays,63900,0,30,true,true))));
        tx.execute(s -> schedules.saveBatch(new TicketRequests.ScheduleBatch(1L,1L,date,date,List.of("16:00"),weekdays,63900,10,30,false,true)));
        assertEquals(26000,number(service.get(APP,1,id(order)),"amount"));
        assertEquals(1,schedules.adminList(1,1,date.substring(0,7)).stream().filter(r -> Boolean.FALSE.equals(r.get("enabled"))).count());
        assertThrows(RuntimeException.class,() -> schedules.adminList(2,1,date.substring(0,7)));
        assertThrows(RuntimeException.class,() -> tx.execute(s -> schedules.saveBatch(new TicketRequests.ScheduleBatch(1L,1L,date,date,List.of("25:00"),weekdays,100,5,30,true,false))));
        var publicRows=(List<?>)schedules.calendar(APP,1,date.substring(0,7)).get("rows"); assertEquals(1,publicRows.size());
    }
    @Test void scheduledTicketCannotBePublishedBeforeConfiguringAvailableDates() {
        var draft=new TicketRequests.Product(null,1L,"新票档","","说明","选择日期与场次",1,0,true,true,"贵宾区","张",1,0,"","");
        assertThrows(RuntimeException.class,() -> tx.execute(s -> catalog.saveProduct(draft)));
        db.update("UPDATE ticket_product SET enabled=false,scheduled=true WHERE id=1");
        var publish=new TicketRequests.Product(1L,1L,"票A","","说明","选择日期与场次",1,0,true,true,"贵宾区","张",1,0,"","");
        assertThrows(RuntimeException.class,() -> tx.execute(s -> catalog.saveProduct(publish)));
        futureSlot(1,"16:00",26000,5);
        tx.execute(s -> catalog.saveProduct(publish)); assertEquals(true,db.one("SELECT enabled FROM ticket_product WHERE id=1").get("enabled"));
    }
    @Test void editingAndPublishingTicketWorksThroughTheProductionStyleRepositoryProxy() throws Exception {
        var field=TicketStore.class.getDeclaredField("jdbc"); field.setAccessible(true);
        assertNull(field.get(db),"The regression must use a proxy whose own JDBC field is uninitialized");
        assertTrue(org.springframework.aop.support.AopUtils.isCglibProxy(db));
        tx.execute(s -> catalog.saveProduct(new TicketRequests.Product(1L,1L,"改名票档","","修改说明","使用时间",26000,5,false)));
        assertEquals("改名票档",db.one("SELECT name FROM ticket_product WHERE id=1").get("name"));
        assertEquals(false,db.one("SELECT enabled FROM ticket_product WHERE id=1").get("enabled"));
        tx.execute(s -> catalog.saveProduct(new TicketRequests.Product(1L,1L,"改名票档","","修改说明","使用时间",26000,5,true)));
        assertEquals(true,db.one("SELECT enabled FROM ticket_product WHERE id=1").get("enabled"));
        long support=tx.execute(s -> catalog.saveSupport(new TicketRequests.Support(null,1L,"客服","PHONE","12345678901",0,true)));
        tx.execute(s -> catalog.saveSupport(new TicketRequests.Support(support,1L,"现场客服","PHONE","12345678902",0,true)));
        assertEquals("现场客服",db.one("SELECT name FROM ticket_support WHERE id=?",support).get("name"));
    }
    @Test void realScheduledPaymentUsesGatewayPriceAndConfirmsOnlyTheSelectedSlotOnce() {
        long slot=futureSlot(1,"16:00",26000,5);
        var order=scheduledOrder(1,slot,"request_real_slot_1");
        long payId=number(db.one("SELECT pay_order_id FROM ticket_order WHERE id=?",id(order)),"payOrderId");
        var payment=payments.get(payId); assertEquals(26000,payment.getPrice());
        payment.setStatus(10).setSuccessTime(TicketScheduleService.now());
        tx.executeWithoutResult(s -> service.sync(id(order),payId)); tx.executeWithoutResult(s -> service.sync(id(order),payId));
        assertEquals("PAID",service.get(APP,1,id(order)).get("status"));
        var inventory=db.one("SELECT held,sold FROM ticket_schedule WHERE id=?",slot);
        assertEquals(0,number(inventory,"held")); assertEquals(1,number(inventory,"sold")); assertEquals(0,held());
    }
    @Test void mysqlDateTimesCanReadAdminAndPublicCalendarWithoutChangingBeijingWallTime() {
        long slot=futureSlot(1,"16:00",26000,5);
        var schedules=new TicketScheduleService(db);
        String date=TicketScheduleService.now().toLocalDate().plusDays(2).toString();
        var admin=schedules.adminList(1,1,date.substring(0,7));
        assertEquals(1,admin.size()); assertEquals(slot,number(admin.get(0),"id"));
        assertEquals(date,admin.get(0).get("performanceDate"));
        assertEquals(date+"T15:30",admin.get(0).get("saleEndAt"));
        var calendar=schedules.calendar(APP,1,date.substring(0,7));
        var publicRows=(List<?>)calendar.get("rows");
        var row=(Map<?,?>)publicRows.get(0);
        assertEquals(date+"T15:30",row.get("saleEndAt"));
        assertFalse(row.containsKey("stock")); assertFalse(row.containsKey("held")); assertFalse(row.containsKey("sold"));
    }
}
