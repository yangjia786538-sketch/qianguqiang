package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

class TicketUserServiceTest {
    TicketStore db; TicketUserService service;
    @BeforeEach void setup() {
        TenantContextHolder.setTenantId(1L);
        var source=new JdbcDataSource();source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        var jdbc=new JdbcTemplate(source);db=new TicketStore(jdbc);ReflectionTestUtils.setField(db,"platformTenant",1L);service=new TicketUserService(db);
        jdbc.execute("CREATE TABLE ticket_channel(id BIGINT,tenant_id BIGINT,name VARCHAR,appid VARCHAR)");
        jdbc.execute("CREATE TABLE member_user(id BIGINT,tenant_id BIGINT,nickname VARCHAR,status INT,deleted BOOLEAN,create_time TIMESTAMP)");
        jdbc.execute("CREATE TABLE ticket_identity(id BIGINT,tenant_id BIGINT,channel_id BIGINT,mobile VARCHAR,openid VARCHAR)");
        jdbc.execute("CREATE TABLE ticket_order(id VARCHAR,tenant_id BIGINT,channel_id BIGINT,identity_id BIGINT,amount INT,paid_at TIMESTAMP,simulated_payment BOOLEAN,refund_status VARCHAR,refund_amount INT,product_name VARCHAR,session_label VARCHAR,quantity INT,status VARCHAR,picked_up BOOLEAN,created_at TIMESTAMP)");
        db.update("INSERT INTO ticket_channel VALUES(1,1,'西安','wxA'),(2,1,'杭州','wxB'),(3,2,'其他租户','wxC')");
        user(11,1,1,"用户甲","13812345678",false);user(12,1,2,"百分%用户","",false);user(13,1,1,"已删除","",true);user(21,2,3,"其他租户","",false);
    }
    void user(long id,long tenant,long channel,String name,String mobile,boolean deleted) {
        db.update("INSERT INTO member_user VALUES(?,?,?,0,?,CURRENT_TIMESTAMP)",id,tenant,name,deleted);
        db.update("INSERT INTO ticket_identity VALUES(?,?,?,?,?)",id,tenant,channel,mobile,"secret-openid-"+id);
    }
    void order(String id,long channel,int amount,boolean paid,boolean simulated,String refund,int refunded) {
        db.update("INSERT INTO ticket_order VALUES(?,1,?,11,?,?,?, ?,?,'千古情','13:00',1,?,false,CURRENT_TIMESTAMP)",id,channel,amount,paid?java.sql.Timestamp.valueOf("2026-11-29 12:00:00"):null,simulated,refund,refunded,paid?"PAID":"WAITING");
    }
    @SuppressWarnings("unchecked") List<Map<String,Object>> rows(Map<String,Object> result){return (List<Map<String,Object>>)result.get("list");}
    @AfterEach void cleanup(){TenantContextHolder.clear();}
    @Test void fullMobileIsRestrictedToVisitorAccess(){
        assertEquals("13812345678",rows(service.list(1L,null,1,20,true)).get(0).get("mobile"));
        assertEquals("138****5678",rows(service.list(1L,null,1,20,false)).get(0).get("mobile"));
        assertEquals("",rows(service.list(2L,null,1,20,true)).get(0).get("mobile"));
    }
    @Test void adminUsesServerPermissionForMobileVisibility(){
        var controller=new cn.iocoder.yudao.module.ticket.controller.admin.AdminTicketController(null,null);
        var permissions=org.mockito.Mockito.mock(cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService.class);
        var users=org.mockito.Mockito.mock(TicketUserService.class);
        ReflectionTestUtils.setField(controller,"users",users);
        ReflectionTestUtils.setField(controller,"permissions",permissions);
        controller.users(1L,null,1,20);
        org.mockito.Mockito.verify(users).list(1L,null,1,20,false);
        org.mockito.Mockito.when(permissions.hasPermission("ticket:order:visitor")).thenReturn(true);
        controller.users(1L,null,1,20);
        org.mockito.Mockito.verify(users).list(1L,null,1,20,true);
    }
    @Test void listsRegisteredUsersWithoutOrdersAndScopesTenantAndChannel() {
        var all=service.list(null,null,1,20);assertEquals(2L,all.get("total"));
        var filtered=service.list(1L,null,1,20);assertEquals(1L,filtered.get("total"));var user=rows(filtered).get(0);
        assertEquals(11,number(user,"id"));assertEquals(0,number(user,"orderCount"));assertEquals("138****5678",user.get("mobile"));assertFalse(user.containsKey("openid"));assertEquals("西安",user.get("channelName"));
        assertEquals(0L,service.list(3L,null,1,20).get("total"));
    }
    @Test void aggregatesOnlyRealPaymentsSubtractsSuccessfulRefundsAndDoesNotMixChannels() {
        order("paid",1,10000,true,false,"NONE",0);order("refund",1,8000,true,false,"SUCCESS",8000);order("pending",1,4000,false,false,"NONE",0);order("test",1,90000,true,true,"NONE",0);order("other-channel",2,77777,true,false,"NONE",0);
        var user=rows(service.list(1L,null,1,20)).get(0);assertEquals(4,number(user,"orderCount"));assertEquals(10000,number(user,"paidAmount"));
    }
    @Test void searchesLiteralWildcardsAndSupportsPagination() {
        assertEquals(1L,service.list(null,"%",1,20).get("total"));assertEquals(1L,service.list(null,"11",1,20).get("total"));assertEquals(1L,service.list(null,"13812345678",1,20).get("total"));
        assertTrue(rows(service.list(null,null,2,10)).isEmpty());assertThrows(RuntimeException.class,()->service.list(null,null,0,20));assertThrows(RuntimeException.class,()->service.list(null,null,1,500));
    }
    @Test void userOrdersAreScopedAndDoNotExposePickupOrIdentityDetails() {
        order("owned",1,100,true,false,"NONE",0);order("mismatched",2,200,true,false,"NONE",0);
        var result=service.orders(1,11,1);assertEquals(1L,result.get("total"));assertEquals("owned",rows(result).get(0).get("id"));assertFalse(rows(result).get(0).containsKey("pickupSuffix"));
        assertThrows(RuntimeException.class,()->service.orders(2,11,1));assertThrows(RuntimeException.class,()->service.orders(3,21,1));assertEquals(0L,service.orders(2,12,1).get("total"));
    }
}
