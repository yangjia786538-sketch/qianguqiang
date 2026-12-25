package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.member.dal.dataobject.user.MemberUserDO;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TicketProfileServiceTest {
    private static final String APP="wx1111111111111111",OTHER="wx2222222222222222";
    private TicketStore db;
    private TicketProfileService service;
    private TicketWechatPhoneClient wechat;
    private MemberUserService members;
    private ValueOperations<String,String> counter;
    @BeforeEach void setup() {
        TenantContextHolder.setTenantId(1L);
        var source=new JdbcDataSource(); source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE");
        source.setURL(source.getURL()+";DB_CLOSE_DELAY=-1");
        new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(source);
        db=new TicketStore(new JdbcTemplate(source)); ReflectionTestUtils.setField(db,"platformTenant",1L);
        db.update("INSERT INTO ticket_channel(id,tenant_id,name,appid,secret_env,pay_app_key,enabled) VALUES(1,1,'A',?,'SECRET_A','keyA',true),(2,1,'B',?,'SECRET_B','keyB',true)",APP,OTHER);
        db.update("INSERT INTO ticket_identity(id,tenant_id,channel_id,openid) VALUES(10,1,1,'openidA'),(20,1,2,'openidB')");
        wechat=mock(TicketWechatPhoneClient.class); members=mock(MemberUserService.class);
        when(members.getUser(anyLong())).thenReturn(MemberUserDO.builder().status(0).build());
        var redis=mock(StringRedisTemplate.class); counter=mock(ValueOperations.class);
        when(redis.opsForValue()).thenReturn(counter); when(counter.increment(anyString())).thenReturn(1L);
        when(wechat.exchange(anyMap(),anyString())).thenReturn(new TicketWechatPhoneClient.Phone("13800138000","86"));
        service=new TicketProfileService(db,wechat,members,redis,new TicketAgreementService(db,new com.fasterxml.jackson.databind.ObjectMapper()));
    }
    @AfterEach void cleanup() { TenantContextHolder.clear(); }
    @Test void phoneAuthorizationPreservesIdentityAndReturnsOnlyAMaskedNumber() {
        assertEquals(false,service.profile(APP,10).get("phoneBound"));
        var profile=service.bind(APP,10,"one-time-phone-code",0L,true);
        assertEquals(APP,profile.get("appid")); assertEquals(true,profile.get("phoneBound"));
        assertEquals("138****8000",profile.get("mobileMasked")); assertFalse(profile.toString().contains("13800138000"));
        var row=db.one("SELECT * FROM ticket_identity WHERE id=10");
        assertEquals("openidA",row.get("openid")); assertEquals(1L,TicketStore.number(row,"channelId"));
        assertNotNull(row.get("phoneVerifiedAt"));
        verify(members,never()).getUserByMobile(anyString());
    }
    @Test void samePhoneAcrossProgramsDoesNotMergeTheirAccounts() {
        service.bind(APP,10,"code-A",0L,true); service.bind(OTHER,20,"code-B",0L,true);
        assertEquals(2L,TicketStore.number(db.one("SELECT COUNT(*) AS n FROM ticket_identity"),"n"));
        assertEquals(10L,TicketStore.number(db.one("SELECT id FROM ticket_identity WHERE channel_id=1"),"id"));
        assertEquals(20L,TicketStore.number(db.one("SELECT id FROM ticket_identity WHERE channel_id=2"),"id"));
        assertEquals(true,service.profile(OTHER,20).get("phoneBound"));
        verify(members,never()).getUserByMobile(anyString());
    }
    @Test void crossProgramOrMissingIdentityIsRejectedBeforeExchangingCodes() {
        assertThrows(RuntimeException.class,() -> service.bind(OTHER,10,"code",0L,true));
        assertThrows(RuntimeException.class,() -> service.profile(APP,20));
        assertThrows(RuntimeException.class,() -> service.bind(APP,99,"code",0L,true));
        verifyNoInteractions(wechat);
    }
    @Test void disabledMemberOrProgramCannotReadOrBindPhone() {
        when(members.getUser(10L)).thenReturn(MemberUserDO.builder().status(1).build());
        assertThrows(RuntimeException.class,() -> service.bind(APP,10,"code",0L,true));
        db.update("UPDATE ticket_channel SET enabled=false WHERE id=2");
        assertThrows(RuntimeException.class,() -> service.profile(OTHER,20));
        verifyNoInteractions(wechat);
    }
    @Test void failedExchangeAndEmptyCodeDoNotChangeBinding() {
        when(wechat.exchange(anyMap(),anyString())).thenThrow(new RuntimeException("fixture remote failure"));
        assertThrows(RuntimeException.class,() -> service.bind(APP,10,"code",0L,true));
        assertEquals(false,service.profile(APP,10).get("phoneBound"));
        assertThrows(RuntimeException.class,() -> service.bind(APP,10,"",0L,true));
        assertNull(db.one("SELECT phone_verified_at FROM ticket_identity WHERE id=10").get("phoneVerifiedAt"));
    }
    @Test void rateLimitAndTenantBoundaryFailBeforeCallingWechat() {
        when(counter.increment(anyString())).thenReturn(6L);
        assertThrows(RuntimeException.class,() -> service.bind(APP,10,"code",0L,true));
        TenantContextHolder.setTenantId(2L);
        assertThrows(RuntimeException.class,() -> service.bind(APP,10,"code",0L,true));
        verifyNoInteractions(wechat);
    }
}
