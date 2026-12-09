package cn.iocoder.yudao.module.ticket.service;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.pay.dal.dataobject.app.PayAppDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.order.PayOrderDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.refund.PayRefundDO;
import cn.iocoder.yudao.module.pay.dal.mysql.refund.PayRefundMapper;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import cn.iocoder.yudao.module.pay.service.refund.PayRefundService;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;
class TicketRefundServiceTest {
 static final String APP="wx1111111111111111",OTHER="wx2222222222222222";
 TicketStore db;TransactionTemplate tx;TicketRefundService refunds;TicketOrderService orders;
 PayRefundService gateway;PayRefundMapper mapper;PayOrderService pay;PayAppService apps;
 Map<Long,PayRefundDO> remote;PayRefundCreateReqDTO submitted;
 @BeforeEach void setup(){
  TenantContextHolder.setTenantId(1L);var ds=new JdbcDataSource();ds.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1;LOCK_TIMEOUT=10000");new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(ds);
  db=new TicketStore(new JdbcTemplate(ds));ReflectionTestUtils.setField(db,"platformTenant",1L);var manager=new DataSourceTransactionManager(ds);tx=new TransactionTemplate(manager);
  gateway=mock(PayRefundService.class);mapper=mock(PayRefundMapper.class);pay=mock(PayOrderService.class);apps=mock(PayAppService.class);refunds=new TicketRefundService(db,manager,gateway,mapper,pay,apps);ReflectionTestUtils.setField(refunds,"simulation",true);orders=new TicketOrderService(db,pay,apps,mock(PayChannelService.class));ReflectionTestUtils.setField(orders,"simulatedPayment",true);
  db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,enabled) VALUES(1,1,'小程序A',?,'A','app1',true),(2,1,'小程序B',?,'B','app2',true)",APP,OTHER);
  db.update("INSERT INTO ticket_identity(id,tenant_id,channel_id,openid) VALUES(11,1,1,'oa'),(12,1,1,'ob'),(22,1,2,'oc')");db.update("INSERT INTO ticket_product(id,tenant_id,channel_id,name,description,session_label,price,stock,enabled) VALUES(1,1,1,'演出票','说明','13:00',12000,10,true),(2,1,2,'其他票','说明','15:00',100,10,true)");
  remote=new HashMap<>();when(apps.validPayApp("app1")).thenReturn(new PayAppDO().setId(10L));when(gateway.createRefund(any())).thenAnswer(i->{submitted=i.getArgument(0);var r=new PayRefundDO().setId(500L).setOrderId(100L).setAppId(10L).setChannelId(101L).setMerchantOrderId(submitted.getMerchantOrderId()).setMerchantRefundId(submitted.getMerchantRefundId()).setRefundPrice(submitted.getPrice()).setStatus(0);remote.put(500L,r);return 500L;});when(gateway.getRefund(anyLong())).thenAnswer(i->remote.get(i.getArgument(0)));when(mapper.selectByAppIdAndMerchantRefundId(anyLong(),anyString())).thenAnswer(i->remote.values().stream().filter(r->Objects.equals(r.getMerchantRefundId(),i.getArgument(1))).findFirst().orElse(null));
 }
 @AfterEach void cleanup(){TenantContextHolder.clear();}
 void rule(boolean enabled,int minutes){
  db.update("DELETE FROM ticket_refund_rule WHERE tenant_id=1 AND channel_id=1 AND product_id=0");
  db.update("INSERT INTO ticket_refund_rule(tenant_id,channel_id,product_id,enabled,before_minutes,fee_bps,note) VALUES(1,1,0,?,?,0,'legacy fixture')",enabled,minutes);
 }
 String paid(){String id=tx.execute(t->string(orders.create(11,new TicketRequests.CreateOrder(APP,1L,1,UUID.randomUUID().toString(),"PHONE","123456"),"127.0.0.1"),"id"));tx.execute(t->orders.submit(APP,11,id,"127.0.0.1"));return id;}
 Map<String,Object> order(String id){return db.one("SELECT * FROM ticket_order WHERE id=?",id);}
 String apply(String id){return refunds.apply(APP,11,id,"行程有变");}
 void real(String id){db.update("UPDATE ticket_order SET simulated_payment=false,pay_order_id=100,pay_channel_id=101 WHERE id=?",id);when(pay.getOrder(100L)).thenReturn(new PayOrderDO().setId(100L).setAppId(10L).setChannelId(101L).setUserId(11L).setPrice(12000).setStatus(10).setRefundPrice(0).setMerchantOrderId(id));}
 @Test void legacyOrderFlagsAndDatesNoLongerBlockManualRefund(){
  String id=paid();rule(false,90);
  db.update("UPDATE ticket_order SET refund_enabled=false,refund_before_minutes=90,refund_rule_text='historic terms',performance_date='2020-01-01',session_time='13:00' WHERE id=?",id);
  assertEquals(true,refunds.lookup(id,null).get("canRefund"));
  String refund=refunds.manual(id,1,12000,"customer verified",99,"ip");
  assertEquals("REFUNDED",order(id).get("status"));assertEquals("historic terms",order(id).get("refundRuleText"));
  assertEquals(0,number(db.one("SELECT fee FROM ticket_refund WHERE id=?",refund),"fee"));
 }
 @Test void savedRealPaymentModeImmediatelyBlocksHistoricalSimulatedRefunds(){
  String id=paid();var settings=mock(TicketPaymentSettingsService.class);when(settings.isSimulated()).thenReturn(false);ReflectionTestUtils.setField(refunds,"paymentSettings",settings);
  assertEquals(false,refunds.lookup(id,null).get("canRefund"));assertThrows(RuntimeException.class,()->refunds.manual(id,1,12000,"verified",99,"ip"));
  assertEquals("PAID",order(id).get("status"));verifyNoInteractions(gateway);
 }
 @Test void oldProgramAndProductRulesDoNotAffectCustomerSupportRefunds(){
  rule(false,300);
  db.update("INSERT INTO ticket_refund_rule(tenant_id,channel_id,product_id,enabled,before_minutes,fee_bps,note) VALUES(1,1,1,false,500,1000,'legacy restriction')");
  var policy=TicketRefundService.policy(db,1,1);assertEquals(true,policy.get("enabled"));assertEquals(0,policy.get("beforeMinutes"));assertEquals(0,policy.get("feeBps"));
  String id=paid();assertEquals(true,refunds.lookup(id,1L).get("canRefund"));refunds.manual(id,1,12000,"verified",99,"ip");
  assertEquals(12000,number(order(id),"refundAmount"));
 }
 @Test void anotherAppBuyerOrTenantCannotAccess(){rule(true,0);String id=paid();assertThrows(RuntimeException.class,()->refunds.detail(OTHER,22,id));assertThrows(RuntimeException.class,()->refunds.apply(APP,12,id,"错误"));TenantContextHolder.setTenantId(2L);assertThrows(RuntimeException.class,()->refunds.lookup(id,null));}
 @Test void repeatedApplyIsIdempotentAndNoGatewayBeforeApproval(){rule(true,0);String id=paid();assertEquals(apply(id),apply(id));assertEquals(1,number(db.one("SELECT COUNT(*) AS count FROM ticket_refund"),"count"));verifyNoInteractions(gateway);}
 @Test void applyingBlocksPickupRejectRestoresIt(){rule(true,0);String id=paid();String r=apply(id);assertThrows(RuntimeException.class,()->tx.executeWithoutResult(t->orders.pickup(id,1)));refunds.review(r,false,"审核不通过",99,"ip");tx.executeWithoutResult(t->orders.pickup(id,1));assertEquals(true,order(id).get("pickedUp"));assertThrows(RuntimeException.class,()->refunds.review(r,true,"",99,"ip"));verifyNoInteractions(gateway);}
 @Test void simulationAuditedAndInventoryRestoredOnce(){rule(true,0);String id=paid();String r=apply(id);refunds.review(r,true,"通过",99,"ip");refunds.dispatch(r,"ip");assertEquals("REFUNDED",order(id).get("status"));assertEquals(0,number(db.one("SELECT sold FROM ticket_product WHERE id=1"),"sold"));assertEquals(3,number(db.one("SELECT COUNT(*) AS count FROM ticket_refund_log WHERE refund_id=?",r),"count"));verifyNoInteractions(gateway,mapper,pay);}
 @Test void realPaymentUsesOriginalRoutingAndWaitsForActualResult(){rule(true,0);String id=paid();real(id);String r=apply(id);db.update("UPDATE ticket_channel SET pay_app_key='replacement' WHERE id=1");refunds.review(r,true,"",99,"ip");assertEquals("app1",submitted.getAppKey());assertEquals(id,submitted.getMerchantOrderId());assertEquals(r,submitted.getMerchantRefundId());assertEquals(12000,submitted.getPrice());assertEquals("PROCESSING",order(id).get("refundStatus"));remote.get(500L).setStatus(10);refunds.sync(r,500L);refunds.sync(r,500L);assertEquals("REFUNDED",order(id).get("status"));assertEquals(0,number(db.one("SELECT sold FROM ticket_product WHERE id=1"),"sold"));}
 @Test void uncertainGatewayKeepsPickupLockedAndRetriesSameId(){rule(true,0);String id=paid();real(id);String r=apply(id);doThrow(new RuntimeException("timeout")).when(gateway).createRefund(any());refunds.review(r,true,"",99,"ip");assertEquals("PROCESSING",order(id).get("refundStatus"));refunds.reconcile();var captor=org.mockito.ArgumentCaptor.forClass(PayRefundCreateReqDTO.class);verify(gateway,times(2)).createRefund(captor.capture());assertTrue(captor.getAllValues().stream().allMatch(q->q.getMerchantRefundId().equals(r)));assertThrows(RuntimeException.class,()->tx.executeWithoutResult(t->orders.pickup(id,1)));}
 @Test void mismatchedAmountAndPaymentCannotSettle(){rule(true,0);String id=paid();real(id);String r=apply(id);refunds.review(r,true,"",99,"ip");remote.get(500L).setStatus(10).setRefundPrice(1);assertThrows(RuntimeException.class,()->refunds.sync(r,500L));assertEquals("PAID",order(id).get("status"));remote.get(500L).setRefundPrice(12000).setOrderId(999L);assertThrows(RuntimeException.class,()->refunds.sync(r,500L));}
 @Test void paymentSuccessBeforeLocalPersistenceRecoversWithoutSecondRefund(){rule(true,0);String id=paid();real(id);String r=apply(id);refunds.review(r,true,"",99,"ip");remote.get(500L).setStatus(10);db.update("UPDATE ticket_refund SET pay_refund_id=NULL WHERE id=?",r);refunds.dispatch(r,"ip");assertEquals("REFUNDED",order(id).get("status"));verify(gateway,times(1)).createRefund(any());}
 @Test void pickedOrdersRemainProtectedWhilePastPerformanceAllowsManualRefund(){
  String id=paid();tx.executeWithoutResult(t->orders.pickup(id,1));assertThrows(RuntimeException.class,()->refunds.manual(id,1,12000,"picked",99,"ip"));
  String next=paid();db.update("UPDATE ticket_order SET performance_date='2020-01-01',session_time='13:00' WHERE id=?",next);
  refunds.manual(next,1,12000,"operator verified",99,"ip");assertEquals("REFUNDED",order(next).get("status"));
 }
 @Test void pickupAndRefundApplicationRaceHasOneWinner()throws Exception{rule(true,0);String id=paid();var pool=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);var wins=new java.util.concurrent.atomic.AtomicInteger();try{var a=pool.submit(()->{TenantContextHolder.setTenantId(1L);try{gate.await();apply(id);wins.incrementAndGet();}catch(Exception ignored){}finally{TenantContextHolder.clear();}});var b=pool.submit(()->{TenantContextHolder.setTenantId(1L);try{gate.await();tx.executeWithoutResult(t->orders.pickup(id,1));wins.incrementAndGet();}catch(Exception ignored){}finally{TenantContextHolder.clear();}});gate.countDown();a.get(10,TimeUnit.SECONDS);b.get(10,TimeUnit.SECONDS);assertEquals(1,wins.get());}finally{pool.shutdownNow();}}
 @Test void confirmedFailureStaysLockedAndManualRetryUsesSameId(){rule(true,0);String id=paid();real(id);String r=apply(id);refunds.review(r,true,"",99,"ip");remote.get(500L).setStatus(20);refunds.sync(r,500L);assertEquals("FAILED",order(id).get("refundStatus"));assertThrows(RuntimeException.class,()->tx.executeWithoutResult(t->orders.pickup(id,1)));refunds.retry(r,99,"ip");assertEquals(r,submitted.getMerchantRefundId());remote.get(500L).setStatus(10);refunds.reconcile();assertEquals("REFUNDED",order(id).get("status"));}
 @Test void simulationCannotRunInProduction(){rule(true,0);String id=paid();ReflectionTestUtils.setField(refunds,"simulation",false);assertThrows(RuntimeException.class,()->apply(id));verifyNoInteractions(gateway);}
 @Test void unpaidOrderCannotApply(){rule(true,0);String id=tx.execute(t->string(orders.create(11,new TicketRequests.CreateOrder(APP,1L,1,UUID.randomUUID().toString(),"PHONE","123456"),"127.0.0.1"),"id"));assertThrows(RuntimeException.class,()->apply(id));}
 @Test void refundListIncludesOnlyMaskedVisitorFieldsAndStaysTenantScoped(){
  rule(true,0);String id=paid();
  db.update("UPDATE ticket_order SET guest_name_masked=?,guest_mobile_masked=?,guest_id_masked=?,guest_cipher=? WHERE id=?","张*","138****1234","110***********1234","encrypted-test",id);
  apply(id);var row=refunds.list(1L,"",1).get(0);
  assertEquals("张*",row.get("guestNameMasked"));assertEquals("138****1234",row.get("guestMobileMasked"));assertEquals("110***********1234",row.get("guestIdMasked"));
  assertFalse(row.containsKey("guestCipher"));assertEquals(id,row.get("orderId"));
  TenantContextHolder.setTenantId(2L);assertThrows(RuntimeException.class,()->refunds.list(null,"",1));
 }

 @Test void customerDetailIsReadOnlyAndLegacyApplicationEndpointIsClosed(){
  rule(true,0);String id=paid();assertEquals(false,refunds.detail(APP,11,id).get("canApply"));
  var controller=new cn.iocoder.yudao.module.ticket.controller.app.AppTicketRefundController(refunds);
  assertThrows(RuntimeException.class,()->controller.apply(new cn.iocoder.yudao.module.ticket.controller.app.AppTicketRefundController.Apply(APP,id,"change")));
  assertEquals(0,number(db.one("SELECT COUNT(*) AS count FROM ticket_refund"),"count"));verifyNoInteractions(gateway);
 }
 @Test void lookupShowsSourceAndMaskedVisitorWithoutPaymentSecrets(){
  rule(true,0);String id=paid();db.update("UPDATE ticket_order SET guest_name_masked='T*',guest_mobile_masked='138****1234',guest_cipher='private-test' WHERE id=?",id);
  var preview=refunds.lookup("  "+id+"  ",1L);
  assertEquals(APP,preview.get("appid"));assertEquals("小程序A",preview.get("channelName"));assertEquals(true,preview.get("canRefund"));
  assertEquals("138****1234",preview.get("guestMobileMasked"));assertFalse(preview.containsKey("guestCipher"));assertFalse(preview.containsKey("identityId"));assertFalse(preview.containsKey("payAppKey"));
  assertThrows(RuntimeException.class,()->refunds.lookup(id,2L));TenantContextHolder.setTenantId(2L);assertThrows(RuntimeException.class,()->refunds.lookup(id,null));
 }
 @Test void manualRefundIsImmediateAuditedAndIdempotent(){
  rule(true,0);String id=paid();String r=refunds.manual(id,1,12000,"customer contacted",99,"ip");
  assertEquals(r,refunds.manual(id,1,12000,"customer contacted",99,"ip"));
  assertEquals("REFUNDED",order(id).get("status"));assertEquals(1,number(db.one("SELECT COUNT(*) AS count FROM ticket_refund"),"count"));
  var stored=db.one("SELECT * FROM ticket_refund WHERE id=?",r);assertEquals(APP,stored.get("appid"));assertEquals("小程序A",stored.get("channelName"));assertEquals(99,number(stored,"reviewedBy"));assertEquals(0,number(stored,"fee"));
  assertEquals("MANUAL_REFUND",refunds.logs(r).get(0).get("action"));assertEquals(99,number(refunds.logs(r).get(0),"operatorId"));
  assertEquals(0,number(db.one("SELECT sold FROM ticket_product WHERE id=1"),"sold"));verifyNoInteractions(gateway,mapper,pay);
 }
 @Test void manualRejectsWrongSourceAmountAndMissingReasonButIgnoresOldRules(){
  rule(true,0);String id=paid();
  assertThrows(RuntimeException.class,()->refunds.manual(id,2,12000,"reason",99,"ip"));
  assertThrows(RuntimeException.class,()->refunds.manual(id,1,1,"reason",99,"ip"));
  assertThrows(RuntimeException.class,()->refunds.manual(id,1,12000," ",99,"ip"));
  assertThrows(RuntimeException.class,()->refunds.manual(id,1,12000,"x".repeat(501),99,"ip"));
  assertEquals(0,number(db.one("SELECT COUNT(*) AS count FROM ticket_refund"),"count"));
  rule(false,0);refunds.manual(id,1,12000,"snapshot allowed",99,"ip");String blocked=paid();
  db.update("UPDATE ticket_order SET refund_enabled=false,refund_before_minutes=300 WHERE id=?",blocked);
  assertEquals(true,refunds.lookup(blocked,null).get("canRefund"));refunds.manual(blocked,1,12000,"operator verified",99,"ip");assertEquals("REFUNDED",order(blocked).get("status"));
 }
 @Test void manualRespectsPaidPickupAndProductionSimulationGuardWithoutDeadline(){
  rule(true,0);String id=paid();db.update("UPDATE ticket_order SET performance_date='2020-01-01',session_time='13:00' WHERE id=?",id);
  refunds.manual(id,1,12000,"operator verified",99,"ip");assertEquals("REFUNDED",order(id).get("status"));
  String picked=paid();tx.executeWithoutResult(t->orders.pickup(picked,1));assertThrows(RuntimeException.class,()->refunds.manual(picked,1,12000,"picked",99,"ip"));
  String unpaid=tx.execute(t->string(orders.create(11,new TicketRequests.CreateOrder(APP,1L,1,UUID.randomUUID().toString(),"PHONE","123456"),"ip"),"id"));
  assertThrows(RuntimeException.class,()->refunds.manual(unpaid,1,12000,"unpaid",99,"ip"));
  String test=paid();ReflectionTestUtils.setField(refunds,"simulation",false);assertThrows(RuntimeException.class,()->refunds.manual(test,1,12000,"test",99,"ip"));verifyNoInteractions(gateway);
 }
 @Test void manualUsesOriginalPaymentRouteAndWaitsForGateway(){
  rule(true,0);String id=paid();real(id);db.update("UPDATE ticket_channel SET pay_app_key='replacement',enabled=false WHERE id=1");
  String r=refunds.manual(id,1,12000,"customer contacted",99,"ip");
  assertEquals("app1",submitted.getAppKey());assertEquals(id,submitted.getMerchantOrderId());assertEquals(12000,submitted.getPrice());assertEquals("PROCESSING",order(id).get("refundStatus"));
  remote.get(500L).setStatus(10);refunds.sync(r,500L);assertEquals("REFUNDED",order(id).get("status"));
 }
 @Test void manualAndPickupRaceHasOneWinner()throws Exception{
  rule(true,0);String id=paid();var pool=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);var wins=new java.util.concurrent.atomic.AtomicInteger();
  try{var a=pool.submit(()->{TenantContextHolder.setTenantId(1L);try{gate.await();refunds.manual(id,1,12000,"reason",99,"ip");wins.incrementAndGet();}catch(Exception ignored){}finally{TenantContextHolder.clear();}});
   var b=pool.submit(()->{TenantContextHolder.setTenantId(1L);try{gate.await();tx.executeWithoutResult(t->orders.pickup(id,1));wins.incrementAndGet();}catch(Exception ignored){}finally{TenantContextHolder.clear();}});
   gate.countDown();a.get(10,TimeUnit.SECONDS);b.get(10,TimeUnit.SECONDS);assertEquals(1,wins.get());
  }finally{pool.shutdownNow();}
 }
 @Test void repeatedManualConfirmationHasOneRefundAndOneStockReversal()throws Exception{
  rule(true,0);String id=paid();var pool=Executors.newFixedThreadPool(2);var gate=new CountDownLatch(1);
  try{java.util.concurrent.Callable<String> action=()->{TenantContextHolder.setTenantId(1L);try{gate.await();return refunds.manual(id,1,12000,"reason",99,"ip");}finally{TenantContextHolder.clear();}};
   var a=pool.submit(action);var b=pool.submit(action);gate.countDown();assertEquals(a.get(10,TimeUnit.SECONDS),b.get(10,TimeUnit.SECONDS));
   assertEquals(1,number(db.one("SELECT COUNT(*) AS count FROM ticket_refund"),"count"));assertEquals(0,number(db.one("SELECT sold FROM ticket_product WHERE id=1"),"sold"));
  }finally{pool.shutdownNow();}
 }

}
