package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import jakarta.validation.Validation;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

class TicketSupportServiceTest {
    TicketStore db; TicketCatalogService service;
    @BeforeEach void setup(){
        TenantContextHolder.setTenantId(1L);
        var source=new JdbcDataSource();source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
        new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(source);
        db=new TicketStore(new JdbcTemplate(source));ReflectionTestUtils.setField(db,"platformTenant",1L);
        var payment=mock(TicketPaymentBinding.class);when(payment.isSimulated()).thenReturn(true);
        service=new TicketCatalogService(db,payment);
        db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,enabled) VALUES(1,1,'A','wx1111111111111111','A','app',true),(2,1,'B','wx2222222222222222','B','app',true)");
    }
    @AfterEach void cleanup(){TenantContextHolder.clear();}
    TicketRequests.Support req(Long id,long channel,String kind,String value,boolean enabled){return new TicketRequests.Support(id,channel,"客服",kind,value,0,enabled);}
    @Test void savesTelephoneAndNativeContactWithoutImageOrSecret(){
        long phone=service.saveSupport(req(null,1,"PHONE"," 400-123-4567 ",true));
        assertEquals("400-123-4567",db.one("SELECT contact_value AS contact FROM ticket_support WHERE id=?",phone).get("contact"));
        long nativeId=service.saveSupport(req(null,1,"NATIVE","ignored",true));
        assertEquals("",db.one("SELECT contact_value AS contact FROM ticket_support WHERE id=?",nativeId).get("contact"));
        assertEquals(2,service.supports(1).size());
    }
    @Test void rejectsQrViaRequestValidationAndServiceWithoutWriting(){
        var legacy=req(null,1,"WECHAT_QR","https://example.com/qr.png",true);
        try(var factory=Validation.buildDefaultValidatorFactory()){assertFalse(factory.getValidator().validate(legacy).isEmpty());}
        assertThrows(RuntimeException.class,()->service.saveSupport(legacy));
        assertEquals(0,number(db.one("SELECT COUNT(*) AS n FROM ticket_support"),"n"));
    }
    @Test void rejectsAnEmptyOrInvalidTelephone(){
        assertThrows(RuntimeException.class,()->service.saveSupport(req(null,1,"PHONE","",true)));
        assertThrows(RuntimeException.class,()->service.saveSupport(req(null,1,"PHONE","abcdef",true)));
    }
    @SuppressWarnings("unchecked")
    @Test void hidesLegacyQrInAdminAndMiniProgramButHonorsChannelAndEnabledState(){
        service.saveSupport(req(null,1,"PHONE","13800138000",true));
        service.saveSupport(req(null,1,"NATIVE","",false));
        service.saveSupport(req(null,2,"NATIVE","",true));
        db.update("INSERT INTO ticket_support(tenant_id,channel_id,name,kind,contact_value,sort_order,enabled) VALUES(1,1,'old','WECHAT_QR','https://example.com/qr.png',0,true)");
        assertEquals(2,service.supports(1).size());assertEquals(1,service.supports(2).size());
        var contacts=(List<Map<String,Object>>)service.catalog("wx1111111111111111").get("supports");
        assertEquals(1,contacts.size());assertEquals("PHONE",contacts.get(0).get("kind"));
    }
    @Test void editingCannotMoveContactAcrossMiniPrograms(){
        long id=service.saveSupport(req(null,1,"PHONE","13800138000",true));
        assertThrows(RuntimeException.class,()->service.saveSupport(req(id,2,"NATIVE","",true)));
        assertEquals("PHONE",service.supports(1).get(0).get("kind"));
    }
}
