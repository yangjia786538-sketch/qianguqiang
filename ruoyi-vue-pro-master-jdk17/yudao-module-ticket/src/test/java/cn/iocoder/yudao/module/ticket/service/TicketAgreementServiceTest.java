package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import static cn.iocoder.yudao.module.ticket.service.TicketAgreementService.*;

class TicketAgreementServiceTest {
    private static final String A="wx1111111111111111", B="wx2222222222222222";
    private TicketStore db;
    private TicketAgreementService service;
    private final Content content=new Content("运营方","123456","","<p>演出<strong>条款</strong></p>","<p>隐私</p>");
    @BeforeEach void setup() {
        TenantContextHolder.setTenantId(1L);
        var source=new JdbcDataSource();
        source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        var jdbc=new JdbcTemplate(source);
        new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(source);
        var initializer=new TicketSchemaInitializer(jdbc);
        initializer.upgradeAgreements();
        db=new TicketStore(jdbc);
        ReflectionTestUtils.setField(db,"platformTenant",1L);
        db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,enabled) VALUES(1,1,'A',?,'a','a',true),(2,1,'B',?,'b','b',true)",A,B);
        db.update("INSERT INTO ticket_identity(id,tenant_id,channel_id,openid) VALUES(10,1,1,'openidA'),(20,1,2,'openidB')");
        service=new TicketAgreementService(db,new ObjectMapper());
    }
    @AfterEach void clear(){TenantContextHolder.clear();}
    @Test void draftsPublicationAndHistory() {
        var original=service.current(A);
        assertEquals(0,original.version());
        assertTrue(original.content().privacy().contains("身份证号"));
        service.write(new Save(1L,0L,content,null),false,21);
        assertEquals(original,service.current(A));
        assertThrows(RuntimeException.class,()->service.write(new Save(1L,0L,content,null),true,21));
        service.write(new Save(1L,1L,content,null),true,21);
        assertEquals(content,service.current(A).content());
        assertEquals(original,service.current(B));
        assertEquals(original,service.history(1,0));
        assertThrows(RuntimeException.class,()->service.history(2,1));
        service.write(new Save(1L,2L,content,null),true,21);
        assertEquals(2,service.current(A).version());
        assertEquals(1,service.history(1,1).version());
        TenantContextHolder.setTenantId(2L);
        assertThrows(RuntimeException.class,()->service.get(1));
    }
    @Test void scheduleAndSupersede() {
        var tomorrow=TicketScheduleService.now().toLocalDate().plusDays(1);
        service.write(new Save(1L,0L,content,tomorrow.toString()),true,21);
        assertEquals(0,service.current(A).version());
        assertEquals(tomorrow.toString(),service.history(1,1).effectiveDate());
        service.write(new Save(1L,1L,content,null),true,21);
        assertEquals(2,service.current(A).version());
        assertEquals(1,db.list("SELECT * FROM ticket_agreement_version WHERE cancelled=true").size());
        assertThrows(RuntimeException.class,()->service.write(new Save(1L,2L,content,"2000-01-01"),true,21));
    }
    @Test void sanitizationAndIncompleteDrafts() {
        var invalid=new Content("","","","<p><br></p>","<script>unsafe</script>");
        service.write(new Save(1L,0L,invalid,""),false,21);
        assertThrows(RuntimeException.class,()->service.write(new Save(1L,1L,invalid,null),true,21));
        var dirty=new Content("主体","","mail@example.com","<p onclick='foo'>新<strong>条款</strong></p>",
                "<script>bad()</script><img src='file:///x'><a href='javascript:bad'>隐私</a>");
        service.write(new Save(1L,1L,dirty,null),true,21);
        assertEquals("<p>新<strong>条款</strong></p>",service.current(A).content().terms());
        assertEquals("隐私",service.current(A).content().privacy());
    }
    @Test void legacyClientsCannotProvideEvidenceOrSkipNewReleases() {
        service.record(1,10,null,null);
        assertTrue(service.consents(1,1).isEmpty());
        service.record(1,10,0L,true);
        assertEquals(1,service.consents(1,1).size());
        service.write(new Save(1L,0L,content,null),true,21);
        assertTrue(assertThrows(RuntimeException.class,()->service.validateConsent(A,null,null)).getMessage().contains("更新小程序"));
        assertThrows(RuntimeException.class,()->service.record(1,10,0L,true));
        assertThrows(RuntimeException.class,()->service.record(1,10,1L,false));
        assertThrows(RuntimeException.class,()->service.record(1,20,1L,true));
        service.record(1,10,1L,true);
        assertEquals(1,TicketStore.number(service.consents(1,1).get(0),"versionNo"));
        assertTrue(service.consents(2,1).isEmpty());
    }
}
