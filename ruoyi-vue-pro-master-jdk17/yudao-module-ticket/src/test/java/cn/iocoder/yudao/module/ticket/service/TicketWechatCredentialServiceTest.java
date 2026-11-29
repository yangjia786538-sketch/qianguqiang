package cn.iocoder.yudao.module.ticket.service;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class TicketWechatCredentialServiceTest {
    @TempDir Path directory;
    JdbcTemplate jdbc; TicketStore db; TicketWechatCredentialService service;
    final String secret="0123456789abcdef0123456789abcdef";
    @BeforeEach void setup() {
        jdbc=new JdbcTemplate(new DriverManagerDataSource("jdbc:h2:mem:"+java.util.UUID.randomUUID()+";MODE=MySQL;DB_CLOSE_DELAY=-1","sa",""));
        db=new TicketStore(jdbc); ReflectionTestUtils.setField(db,"platformTenant",1L); TenantContextHolder.setTenantId(1L);
        jdbc.execute("CREATE TABLE ticket_channel(id BIGINT,tenant_id BIGINT,appid VARCHAR(32),secret_env VARCHAR(100))");
        jdbc.execute("INSERT INTO ticket_channel VALUES(1,1,'wx1111111111111111','TEST_ABSENT_WECHAT_SECRET'),(2,1,'wx2222222222222222','TEST_ABSENT_WECHAT_SECRET'),(3,2,'wx3333333333333333','TEST_ABSENT_WECHAT_SECRET')");
        service=new TicketWechatCredentialService(db); ReflectionTestUtils.setField(service,"keyFile",directory.resolve("key").toString()); service.initialize();
    }
    @AfterEach void clean() { TenantContextHolder.clear(); }
    java.util.Map<String,Object> channel(long id) {return db.one("SELECT * FROM ticket_channel WHERE id=?",id);}
    @Test void encryptedSaveDoesNotReturnSecretAndReloadsWithoutRestart() {
        assertEquals(false,service.status(1).get("configured")); service.save(1,secret);
        String ciphertext=jdbc.queryForObject("SELECT encrypted_secret FROM ticket_wechat_credential WHERE channel_id=1",String.class);
        assertFalse(ciphertext.contains(secret)); assertEquals(secret,service.resolve(channel(1)));
        assertEquals(java.util.Map.of("configured",true,"source","BACKEND"),service.status(1));
        String next="abcdef0123456789abcdef0123456789"; service.save(1,next); assertEquals(next,service.resolve(channel(1)));
        service.initialize(); assertEquals(next,service.resolve(channel(1)));
    }
    @Test void wrongTenantAndInvalidInputCannotWrite() {
        assertThrows(RuntimeException.class,()->service.save(3,secret));
        assertThrows(RuntimeException.class,()->service.save(1,"short"));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM ticket_wechat_credential",Integer.class));
    }
    @Test void ciphertextCannotMoveBetweenAppsOrBeTampered() {
        service.save(1,secret); String encrypted=jdbc.queryForObject("SELECT encrypted_secret FROM ticket_wechat_credential WHERE channel_id=1",String.class);
        jdbc.update("INSERT INTO ticket_wechat_credential(tenant_id,channel_id,encrypted_secret) VALUES(1,2,?)",encrypted);
        assertThrows(RuntimeException.class,()->service.resolve(channel(2)));
        jdbc.update("UPDATE ticket_wechat_credential SET encrypted_secret='invalid' WHERE channel_id=1");
        var error=assertThrows(RuntimeException.class,()->service.resolve(channel(1))); assertFalse(error.toString().contains(secret)); assertNull(error.getCause());
    }
    @Test void missingKeyFailsClosedWithoutGeneratingReplacement() throws Exception {
        service.save(1,secret); Files.delete(directory.resolve("key"));
        assertThrows(RuntimeException.class,()->service.resolve(channel(1))); assertThrows(RuntimeException.class,()->service.save(2,secret)); assertFalse(Files.exists(directory.resolve("key")));
    }
    @Test void authenticatedEncryptionUsesUniqueNonceAndRejectsWrongKey() {
        byte[] key=new byte[32]; String a=TicketWechatCredentialService.encrypt(secret,key,"1:1:appid"), b=TicketWechatCredentialService.encrypt(secret,key,"1:1:appid");
        assertNotEquals(a,b); key[0]=1; assertThrows(RuntimeException.class,()->TicketWechatCredentialService.decrypt(a,key,"1:1:appid"));
    }
}
