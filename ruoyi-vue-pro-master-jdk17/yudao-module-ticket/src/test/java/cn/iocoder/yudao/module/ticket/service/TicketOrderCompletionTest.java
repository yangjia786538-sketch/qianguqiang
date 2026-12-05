package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import java.time.*;
import java.sql.Timestamp;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

class TicketOrderCompletionTest {
    static final String APP="wx1111111111111111",OTHER="wx2222222222222222";
    TicketStore db;TicketOrderService service;
    @BeforeEach void setup(){
        TenantContextHolder.setTenantId(1L);
        var source=new JdbcDataSource();source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(source);
        db=new TicketStore(new JdbcTemplate(source));ReflectionTestUtils.setField(db,"platformTenant",1L);
        service=new TicketOrderService(db,mock(PayOrderService.class),mock(PayAppService.class),mock(PayChannelService.class));
        db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,enabled) VALUES(1,1,'A',?,'A','app',true),(2,1,'B',?,'B','app',true)",APP,OTHER);
        db.update("INSERT INTO ticket_product(id,tenant_id,channel_id,name,description,session_label,price,stock) VALUES(1,1,1,'票','票','13:00',100,100),(2,1,2,'票','票','13:00',100,100)");
        db.update("INSERT INTO ticket_identity(id,tenant_id,channel_id,openid) VALUES(11,1,1,'one'),(12,1,2,'two')");
    }
    @AfterEach void cleanup(){TenantContextHolder.clear();}
    void order(String id,String status,String refund,LocalDateTime start,boolean picked,long channel){
        db.update("INSERT INTO ticket_order(id,tenant_id,channel_id,identity_id,product_id,product_name,session_label,quantity,amount,request_key,pay_app_key,pay_channel_id,appid,pickup_type,pickup_suffix,expires_at,status,refund_status,performance_date,session_time,picked_up) VALUES(?,1,?,?,?,'票','演出',1,100,?,'app',0,?,'PHONE','123456',CURRENT_TIMESTAMP,?,?,?,?,?)",id,channel,channel==1?11:12,channel,id,channel==1?APP:OTHER,status,refund,start==null?null:java.sql.Date.valueOf(start.toLocalDate()),start==null?"":start.toLocalTime().withSecond(0).withNano(0).toString(),picked);
    }
    Map<String,Object> row(String status,String refund,String date,String time){var r=new HashMap<String,Object>();r.put("status",status);r.put("refundStatus",refund);r.put("performanceDate",date);r.put("sessionTime",time);r.put("pickedUp",false);return r;}
    @Test void completionBoundaryCrossesMidnightWithoutClaimingPickup(){
        var raw=row("PAID","NONE","2026-12-05","23:30");
        assertEquals("PAID",TicketOrderCompletion.decorate(raw,LocalDateTime.parse("2026-12-06T01:29:59"),120).get("displayState"));
        var ended=TicketOrderCompletion.decorate(raw,LocalDateTime.parse("2026-12-06T01:30:00"),120);
        assertEquals("COMPLETED",ended.get("displayState"));assertEquals("PAID",ended.get("status"));assertEquals(false,ended.get("pickedUp"));assertFalse(raw.containsKey("displayState"));
    }
    @Test void missingOrInvalidPerformanceTimeNeverCompletesFromPaymentOrCreationTime(){
        var now=LocalDateTime.parse("2026-12-06T12:00:00");
        for(var raw:List.of(row("PAID","NONE",null,"13:00"),row("PAID","NONE","2026-12-05",""),row("PAID","NONE","2026-12-05","25:00"),row("PAID","NONE","invalid","13:00")))
            assertEquals("PAID",TicketOrderCompletion.decorate(raw,now,120).get("displayState"));
    }
    @Test void unpaidClosedAndActiveRefundOrdersAreNeverCompleted(){
        var now=LocalDateTime.parse("2026-12-06T12:00:00");
        for(String status:List.of("WAITING","CLOSED","REFUNDED"))assertNotEquals("COMPLETED",TicketOrderCompletion.decorate(row(status,"NONE","2026-12-05","13:00"),now,120).get("displayState"));
        for(String refund:List.of("APPLIED","PROCESSING","SUCCESS","FAILED"))assertNotEquals("COMPLETED",TicketOrderCompletion.decorate(row("PAID",refund,"2026-12-05","13:00"),now,120).get("displayState"));
        assertEquals("COMPLETED",TicketOrderCompletion.decorate(row("PAID","REJECTED","2026-12-05","13:00"),now,120).get("displayState"));
    }
    @Test void listFiltersAndSummaryUseTheSameTimeRuleAndKeepRefundHistory(){
        var now=TicketScheduleService.now();var past=now.minusHours(3);var live=now.minusHours(1);
        order("ended","PAID","NONE",past,false,1);order("live","PAID","NONE",live,false,1);order("picked-live","PAID","NONE",live,true,1);order("no-date","PAID","NONE",null,false,1);
        order("waiting","WAITING","NONE",past,false,1);order("closed","CLOSED","NONE",past,false,1);order("refund","REFUNDED","SUCCESS",past,false,1);order("review","PAID","APPLIED",past,false,1);order("rejected","PAID","REJECTED",past,false,1);
        order("other-app","PAID","NONE",past,false,2);
        var summary=service.summary(APP,11);assertEquals(9,number(summary,"total"));assertEquals(3,number(summary,"paid"));assertEquals(2,number(summary,"completed"));assertEquals(3,number(summary,"refunds"));
        assertEquals(3,service.mine(APP,11,1,"PAID","").size());assertEquals(2,service.mine(APP,11,1,"COMPLETED","").size());
        assertEquals(3,service.mine(APP,11,1,"READY","").size());assertEquals(2,service.mine(APP,11,1,"PICKED","").size());
        assertTrue(service.mine(APP,11,1,"COMPLETED","").stream().allMatch(r->"COMPLETED".equals(r.get("displayState"))));
    }
    @Test void getDecoratesWithoutMutatingPaymentOrPickupAndKeepsUserIsolation(){
        var start=TicketScheduleService.now().minusHours(3);order("one","PAID","NONE",start,false,1);
        var result=service.get(APP,11,"one");assertEquals("COMPLETED",result.get("displayState"));assertTrue(result.get("completionAt") instanceof Timestamp);
        var stored=db.one("SELECT status,picked_up FROM ticket_order WHERE id='one'");assertEquals("PAID",stored.get("status"));assertEquals(false,stored.get("pickedUp"));
        assertThrows(RuntimeException.class,()->service.get(APP,12,"one"));assertThrows(RuntimeException.class,()->service.get(OTHER,12,"one"));
    }
    @Test void configuredDurationIsUsedByDetailsFiltersAndSummary(){
        order("duration","PAID","NONE",TicketScheduleService.now().minusMinutes(90),false,1);
        assertEquals("PAID",service.get(APP,11,"duration").get("displayState"));
        ReflectionTestUtils.setField(service,"completionAfterMinutes",60);
        assertEquals("COMPLETED",service.get(APP,11,"duration").get("displayState"));assertEquals(1,number(service.summary(APP,11),"completed"));assertEquals(1,service.mine(APP,11,1,"COMPLETED","").size());
    }
}
