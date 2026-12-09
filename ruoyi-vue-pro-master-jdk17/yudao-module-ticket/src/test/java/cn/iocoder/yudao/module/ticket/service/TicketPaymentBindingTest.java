package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.module.pay.dal.dataobject.app.PayAppDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TicketPaymentBindingTest {
    private static final String APP="wx1111111111111111", OTHER="wx2222222222222222";
    private PayAppService apps;
    private PayChannelService channels;
    private TicketPaymentBinding binding;
    @BeforeEach void setup() {
        apps=mock(PayAppService.class); channels=mock(PayChannelService.class);
        binding=new TicketPaymentBinding(apps,channels);
        ReflectionTestUtils.setField(binding,"merchantId","unified-mch");
        when(apps.getAppList()).thenReturn(List.of(app(1,"old-key"),app(2,"second-key"),app(3,"alternative")));
    }
    private PayAppDO app(long id,String key) { return new PayAppDO().setId(id).setAppKey(key).setStatus(0); }
    @Test void simulationCanEnableWithoutPaymentCredentialsAndRetainsTheLiveAssociation() {
        ReflectionTestUtils.setField(binding,"simulatedPayment",true);
        ReflectionTestUtils.setField(binding,"merchantId","");
        assertTrue(binding.isSimulated());
        assertEquals("qgq_"+APP,binding.resolve(APP,null,true));
        assertEquals("old-key",binding.resolve(APP,"old-key",true));
        verifyNoInteractions(apps,channels);
        ReflectionTestUtils.setField(binding,"simulatedPayment",false);
        assertThrows(RuntimeException.class,() -> binding.resolve(APP,"old-key",true));
    }
    @Test void runtimeModeUsesTheSavedPaymentSettingWithoutRestartingTheBindingService() {
        ReflectionTestUtils.setField(binding,"simulatedPayment",true);
        var settings=mock(TicketPaymentSettingsService.class);ReflectionTestUtils.setField(binding,"paymentSettings",settings);
        when(settings.isSimulated()).thenReturn(true);assertTrue(binding.isSimulated());
        when(settings.isSimulated()).thenReturn(false);assertFalse(binding.isSimulated());
        when(settings.merchantId(anyString())).thenReturn("unified-mch");
        when(channels.getChannelListByAppIds(any())).thenReturn(List.of(channel(1,APP,"unified-mch")));
        assertEquals("old-key",binding.resolve(APP,null,true));
    }
    private PayChannelDO channel(long appId,String wxAppid,String merchant) {
        var config=new WxPayClientConfig();
        config.setAppId(wxAppid); config.setMchId(merchant);
        return new PayChannelDO().setAppId(appId).setCode("wx_lite").setStatus(0).setConfig(config);
    }
    @Test void programsUseSeparateInternalLinksToTheSameMerchantWithoutManualKeys() {
        when(channels.getChannelListByAppIds(any())).thenReturn(List.of(channel(1,APP,"unified-mch"),channel(2,OTHER,"unified-mch")));
        assertEquals("old-key",binding.resolve(APP,null,true));
        assertEquals("second-key",binding.resolve(OTHER,null,true));
    }
    @Test void ignoresOtherMerchantsOtherProgramsAndDisabledPaymentSettings() {
        when(channels.getChannelListByAppIds(any())).thenReturn(List.of(channel(1,APP,"other-mch"),channel(2,OTHER,"unified-mch"),channel(3,APP,"unified-mch").setStatus(1)));
        assertThrows(RuntimeException.class,()->binding.resolve(APP,null,true));
        assertEquals("qgq_"+APP,binding.resolve(APP,null,false));
    }
    @Test void disabledPaymentApplicationsCannotBeSelected() {
        when(apps.getAppList()).thenReturn(List.of(app(1,"old-key").setStatus(1)));
        assertThrows(RuntimeException.class,()->binding.resolve(APP,null,true));
        verifyNoInteractions(channels);
    }
    @Test void existingCorrectAssociationWinsWhenThereAreSeveralMatchingConfigurations() {
        when(channels.getChannelListByAppIds(any())).thenReturn(List.of(channel(1,APP,"unified-mch"),channel(3,APP,"unified-mch")));
        assertEquals("old-key",binding.resolve(APP,"old-key",true));
        assertThrows(RuntimeException.class,()->binding.resolve(APP,null,true));
    }
    @Test void missingMerchantAllowsDraftsButNeverClaimsAnEnabledPaymentConnection() {
        ReflectionTestUtils.setField(binding,"merchantId","");
        assertEquals("legacy-key",binding.resolve(APP,"legacy-key",false));
        assertThrows(RuntimeException.class,()->binding.resolve(APP,null,true));
        verifyNoInteractions(apps,channels);
    }
    @Test void aPreviouslyGeneratedDraftKeyIsReplacedByTheActualMatchingPaymentApplication() {
        when(channels.getChannelListByAppIds(any())).thenReturn(List.of(channel(1,APP,"unified-mch")));
        assertEquals("old-key",binding.resolve(APP,"qgq_"+APP,true));
    }
    @Test void catalogCanSaveAndEditWithoutAPaymentKeyAndKeepsItsWorkingAssociation() {
        TenantContextHolder.setTenantId(1L);
        try {
            var source=new JdbcDataSource();
            source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
            new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(source);
            var db=new TicketStore(new JdbcTemplate(source)); ReflectionTestUtils.setField(db,"platformTenant",1L);
            var catalog=new TicketCatalogService(db,binding);
            when(channels.getChannelListByAppIds(any())).thenReturn(List.of(channel(1,APP,"unified-mch")));
            long id=catalog.saveChannel(new TicketRequests.Channel(null,"First",APP,"QGQ_WX_SECRET_FIRST",null,"","#3266F5",true));
            assertEquals("old-key",db.one("SELECT pay_app_key FROM ticket_channel WHERE id=?",id).get("payAppKey"));
            when(channels.getChannelListByAppIds(any())).thenReturn(List.of(channel(1,APP,"unified-mch"),channel(3,APP,"unified-mch")));
            catalog.saveChannel(new TicketRequests.Channel(id,"Renamed",APP,"QGQ_WX_SECRET_FIRST","alternative","","#3266F5",true));
            assertEquals("old-key",db.one("SELECT pay_app_key FROM ticket_channel WHERE id=?",id).get("payAppKey"));
        } finally { TenantContextHolder.clear(); }
    }
    @Test void simpleFormGeneratesLoginReferenceAndDailyEditsKeepLegacyReference() {
        TenantContextHolder.setTenantId(1L);
        try {
            var request=new TicketRequests.Channel(null,"Draft",APP,null,null,"","#3266F5",false);
            try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()) {
                assertTrue(factory.getValidator().validate(request).isEmpty(),"The simple form must not require internal connection fields");
            }
            var source=new JdbcDataSource();
            source.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");
            new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(source);
            var jdbc=new JdbcTemplate(source);
            var db=new TicketStore(jdbc); ReflectionTestUtils.setField(db,"platformTenant",1L);
            var catalog=new TicketCatalogService(db,binding);
            long id=catalog.saveChannel(request);
            assertEquals("QGQ_WX_SECRET_"+APP.toUpperCase(Locale.ROOT),db.one("SELECT secret_env FROM ticket_channel WHERE id=?",id).get("secretEnv"));
            jdbc.update("UPDATE ticket_channel SET secret_env=? WHERE id=?","QGQ_WX_SECRET_LEGACY",id);
            catalog.saveChannel(new TicketRequests.Channel(id,"New name",APP,null,null,"","#3266F5",false));
            assertEquals("QGQ_WX_SECRET_LEGACY",db.one("SELECT secret_env FROM ticket_channel WHERE id=?",id).get("secretEnv"));
            catalog.saveChannel(new TicketRequests.Channel(id,"New image",APP,"QGQ_WX_SECRET_OTHER",null,"","#3266F5",false));
            assertEquals("QGQ_WX_SECRET_LEGACY",db.one("SELECT secret_env FROM ticket_channel WHERE id=?",id).get("secretEnv"));
        } finally { TenantContextHolder.clear(); }
    }
}
