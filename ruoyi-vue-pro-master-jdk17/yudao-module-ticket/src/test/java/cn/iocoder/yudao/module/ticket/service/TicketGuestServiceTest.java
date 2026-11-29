package cn.iocoder.yudao.module.ticket.service;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;
class TicketGuestServiceTest {
 @TempDir Path temp;TicketStore db;TicketGuestService guests;TicketOrderService orders;TransactionTemplate tx;PayOrderService pay;
 static final String APP="wx1111111111111111";
 static TicketRequests.Guest sample(){return new TicketRequests.Guest("张三","13800123456","11010519491231002X");}
 @BeforeEach void setup(){TenantContextHolder.setTenantId(1L);var ds=new JdbcDataSource();ds.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(ds);db=new TicketStore(new JdbcTemplate(ds));ReflectionTestUtils.setField(db,"platformTenant",1L);tx=new TransactionTemplate(new DataSourceTransactionManager(ds));guests=new TicketGuestService(db);ReflectionTestUtils.setField(guests,"keyFile",temp.resolve("visitor.key").toString());pay=mock(PayOrderService.class);orders=new TicketOrderService(db,pay,mock(PayAppService.class),mock(PayChannelService.class));ReflectionTestUtils.setField(orders,"simulatedPayment",true);ReflectionTestUtils.setField(orders,"guests",guests);db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,enabled) VALUES(1,1,'A',?,'A','app1',true)",APP);db.update("INSERT INTO ticket_identity(id,tenant_id,channel_id,openid) VALUES(11,1,1,'oa'),(12,1,1,'ob')");db.update("INSERT INTO ticket_product(id,tenant_id,channel_id,name,description,session_label,price,stock,enabled) VALUES(1,1,1,'票','说明','13:00',12000,10,true)");}
 @AfterEach void cleanup(){TenantContextHolder.clear();}
 Map<String,Object> create(String key,TicketRequests.Guest g){return tx.execute(t->orders.createWithGuest(11,new TicketRequests.CreateOrder(APP,1L,1,key,"PHONE","000000",null,g),"127.0.0.1"));}
 @Test void validatesAllFieldsAndNormalizesX(){var g=TicketGuestService.validate(new TicketRequests.Guest(" 张三 ","13800123456","11010519491231002x"));assertEquals(sample(),g);assertThrows(RuntimeException.class,()->TicketGuestService.validate(null));assertThrows(RuntimeException.class,()->TicketGuestService.validate(new TicketRequests.Guest("张三1","13800123456",sample().idCard())));assertThrows(RuntimeException.class,()->TicketGuestService.validate(new TicketRequests.Guest("张三","123456",sample().idCard())));assertThrows(RuntimeException.class,()->TicketGuestService.validate(new TicketRequests.Guest("张三",sample().mobile(),"110105194912310021")));}
 @Test void fullDataEncryptedListsMaskedAndRevealAudited(){var o=create("guest_request_123456",sample());String id=string(o,"id");String cipher=string(db.one("SELECT guest_cipher FROM ticket_order WHERE id=?",id),"guestCipher");assertFalse(cipher.contains(sample().mobile()));assertFalse(cipher.contains(sample().idCard()));assertFalse(o.containsKey("guestCipher"));assertEquals("138****3456",o.get("guestMobileMasked"));assertEquals("张*",o.get("guestNameMasked"));assertEquals("123456",o.get("pickupSuffix"));assertEquals(sample(),tx.execute(t->guests.reveal(id,1,"现场核验")));assertEquals(1,number(db.one("SELECT COUNT(*) AS count FROM ticket_guest_access_log"),"count"));assertThrows(RuntimeException.class,()->tx.execute(t->guests.reveal(id,1,"")));}
 @Test void retriesSameOrderButCannotChangeVisitor(){var o=create("guest_request_123456",sample());assertEquals(o.get("id"),create("guest_request_123456",sample()).get("id"));assertThrows(RuntimeException.class,()->create("guest_request_123456",new TicketRequests.Guest("李四",sample().mobile(),sample().idCard())));assertEquals(1,number(db.one("SELECT held FROM ticket_product WHERE id=1"),"held"));}
 @Test void invalidGuestNeverHoldsInventoryOrInvokesPayment(){assertThrows(RuntimeException.class,()->create("guest_request_123456",null));assertEquals(0,number(db.one("SELECT held FROM ticket_product WHERE id=1"),"held"));verifyNoInteractions(pay);}
 @Test void ciphertextCannotBeCopiedBetweenOrders(){var a=create("guest_request_123456",sample());var b=create("guest_request_234567",sample());String cipher=string(db.one("SELECT guest_cipher FROM ticket_order WHERE id=?",a.get("id")),"guestCipher");db.update("UPDATE ticket_order SET guest_cipher=? WHERE id=?",cipher,b.get("id"));assertThrows(RuntimeException.class,()->tx.execute(t->guests.reveal(string(b,"id"),1,"核验")));}
 @Test void missingKeyMustNotSilentlyRegenerate()throws Exception{var o=create("guest_request_123456",sample());Files.delete(temp.resolve("visitor.key"));assertThrows(RuntimeException.class,()->guests.prepare());assertFalse(Files.exists(temp.resolve("visitor.key")));assertThrows(RuntimeException.class,()->tx.execute(t->guests.reveal(string(o,"id"),1,"核验")));}
 @Test void appBuyerAndTenantIsolationRemainEnforced(){var o=create("guest_request_123456",sample());assertThrows(RuntimeException.class,()->orders.get(APP,12,string(o,"id")));TenantContextHolder.setTenantId(2L);assertThrows(RuntimeException.class,()->tx.execute(t->guests.reveal(string(o,"id"),1,"核验")));}
 @Test void guestDtoDoesNotExposePersonalDataInLogs(){String log=sample().toString();assertFalse(log.contains(sample().name()));assertFalse(log.contains(sample().mobile()));assertFalse(log.contains(sample().idCard()));}
}
