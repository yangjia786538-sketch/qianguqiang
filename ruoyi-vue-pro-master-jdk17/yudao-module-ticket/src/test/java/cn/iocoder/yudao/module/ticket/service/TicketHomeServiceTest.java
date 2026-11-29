package cn.iocoder.yudao.module.ticket.service;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;
import static org.junit.jupiter.api.Assertions.*;
class TicketHomeServiceTest {
 TicketStore db;TicketHomeService service;TransactionTemplate tx;
 @BeforeEach void setup(){TenantContextHolder.setTenantId(1L);var ds=new JdbcDataSource();ds.setURL("jdbc:h2:mem:"+java.util.UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(ds);db=new TicketStore(new JdbcTemplate(ds));ReflectionTestUtils.setField(db,"platformTenant",1L);service=new TicketHomeService(db,new ObjectMapper());tx=new TransactionTemplate(new DataSourceTransactionManager(ds));db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,banner_url,enabled) VALUES(1,1,'A','wx1111111111111111','QGQ_WX_SECRET_A','app','https://example.com/a.jpg',true),(2,1,'B','wx2222222222222222','QGQ_WX_SECRET_B','app','',true),(3,2,'Other','wx3333333333333333','QGQ_WX_SECRET_C','app','',true)");db.update("INSERT INTO ticket_product(id,tenant_id,channel_id,name,description,session_label,price,stock,enabled) VALUES(11,1,1,'A票','说明','13:00',100,10,true),(22,1,2,'B票','说明','13:00',100,10,true)");}
 @AfterEach void cleanup(){TenantContextHolder.clear();}
 TicketHomeService.Config config(Long target){return new TicketHomeService.Config("https://example.com/new.jpg","新标题","新简介",false,true,20,false,"选票",target);}
 @Test void legacyBannerAndNameRemainUntilPublished(){var c=service.published(db.channel("wx1111111111111111"));assertEquals("A",c.title());assertEquals("https://example.com/a.jpg",c.bannerUrl());assertEquals(0L,service.get(1).get("revision"));}
 @Test void savingDraftDoesNotAffectPublishedAndOtherApp(){tx.execute(s->service.save(new TicketHomeService.Save(1L,0L,config(11L))));assertEquals("A",service.published(db.channel("wx1111111111111111")).title());assertEquals("B",service.published(db.channel("wx2222222222222222")).title());assertTrue((Boolean)service.get(1).get("hasDraftChanges"));tx.execute(s->service.publish(new TicketHomeService.Publish(1L,1L)));assertEquals(config(11L),service.published(db.channel("wx1111111111111111")));assertEquals(1L,service.get(1).get("publishedVersion"));assertFalse((Boolean)service.get(1).get("hasDraftChanges"));}
 @Test void staleSaveAndPublishCannotOverwrite(){tx.execute(s->service.save(new TicketHomeService.Save(1L,0L,config(null))));assertThrows(RuntimeException.class,()->tx.execute(s->service.save(new TicketHomeService.Save(1L,0L,config(11L)))));assertThrows(RuntimeException.class,()->tx.execute(s->service.publish(new TicketHomeService.Publish(1L,0L))));assertEquals(1L,service.get(1).get("revision"));}
 @Test void targetMustBelongToThisAppAndBeEnabledAtPublish(){assertThrows(RuntimeException.class,()->tx.execute(s->service.save(new TicketHomeService.Save(1L,0L,config(22L)))));tx.execute(s->service.save(new TicketHomeService.Save(1L,0L,config(11L))));db.update("UPDATE ticket_product SET enabled=false WHERE id=11");assertThrows(RuntimeException.class,()->tx.execute(s->service.publish(new TicketHomeService.Publish(1L,1L))));assertEquals("A",service.published(db.channel("wx1111111111111111")).title());}
 @Test void tenantIsolationAndDraftRequired(){assertThrows(RuntimeException.class,()->service.get(3));assertThrows(RuntimeException.class,()->tx.execute(s->service.publish(new TicketHomeService.Publish(1L,0L))));TenantContextHolder.setTenantId(2L);assertThrows(RuntimeException.class,()->service.get(1));}
 @Test void configValidationRejectsUnsafeUrlAndInvalidPosition(){try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){var validator=factory.getValidator();assertTrue(validator.validate(config(null)).isEmpty());assertFalse(validator.validate(new TicketHomeService.Config("javascript:alert(1)","t","s",true,true,101,true,"",null)).isEmpty());}}
}
