package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.controller.admin.app.vo.*;
import cn.iocoder.yudao.module.pay.controller.admin.channel.vo.*;
import cn.iocoder.yudao.module.pay.dal.dataobject.app.PayAppDO;
import cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO;
import cn.iocoder.yudao.module.pay.dal.mysql.channel.PayChannelMapper;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.*;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import cn.iocoder.yudao.module.pay.framework.pay.config.PayProperties;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.*;
import cn.iocoder.yudao.module.pay.service.order.PayOrderServiceImpl;
import cn.iocoder.yudao.module.pay.service.refund.PayRefundServiceImpl;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import java.math.BigInteger;
import java.nio.file.*;
import java.security.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

class TicketPaymentSettingsServiceTest {
    static final String APP="wx1111111111111111",OTHER="wx2222222222222222",MCH="1000000001",API_KEY="a".repeat(32),BASE="https://admin.example.com";
    static KeyPair pair;
    static String certificate,privateKey,publicKey;
    @TempDir Path temporary;
    TicketStore db;TicketPaymentCrypto crypto;TicketPaymentSettingsService service;ObjectMapper json;
    PayAppService apps;PayChannelService channels;
    Map<Long,PayAppDO> payApps;Map<Long,PayChannelDO> payChannels;AtomicLong sequence;
    long first,second;
    TransactionTemplate tx;
    static String pem(String label,byte[] bytes){return "-----BEGIN "+label+"-----\n"+Base64.getMimeEncoder(64,new byte[]{'\n'}).encodeToString(bytes)+"\n-----END "+label+"-----";}
    static String cert(KeyPair keys,Instant from,Instant until) throws Exception {
        var subject=new X500Name("CN="+MCH);
        var holder=new JcaX509v3CertificateBuilder(subject,BigInteger.valueOf(12345),Date.from(from),Date.from(until),subject,keys.getPublic()).build(new JcaContentSignerBuilder("SHA256withRSA").build(keys.getPrivate()));
        return pem("CERTIFICATE",holder.getEncoded());
    }
    @BeforeAll static void material() throws Exception {
        var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);pair=generator.generateKeyPair();
        privateKey=pem("PRIVATE KEY",pair.getPrivate().getEncoded());publicKey=pem("PUBLIC KEY",pair.getPublic().getEncoded());
        certificate=cert(pair,Instant.now().minusSeconds(86400),Instant.now().plusSeconds(86400*180));
    }
    @BeforeEach void setup() {
        TenantContextHolder.setTenantId(1L);
        var ds=new JdbcDataSource();ds.setURL("jdbc:h2:mem:"+UUID.randomUUID()+";MODE=MySQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1");new ResourceDatabasePopulator(new ClassPathResource("qgq-ticket.sql")).execute(ds);
        db=new TicketStore(new JdbcTemplate(ds));ReflectionTestUtils.setField(db,"platformTenant",1L);
        tx=new TransactionTemplate(new DataSourceTransactionManager(ds));
        crypto=new TicketPaymentCrypto(db);ReflectionTestUtils.setField(crypto,"keyFile",temporary.resolve("payment.key").toString());
        apps=mock(PayAppService.class);channels=mock(PayChannelService.class);json=new ObjectMapper();payApps=new HashMap<>();payChannels=new HashMap<>();sequence=new AtomicLong(100);
        when(apps.getAppList()).thenAnswer(i->new ArrayList<>(payApps.values()));
        when(apps.createApp(any())).thenAnswer(i->{PayAppCreateReqVO r=i.getArgument(0);long id=sequence.incrementAndGet();var value=new PayAppDO().setId(id).setAppKey(r.getAppKey()).setName(r.getName()).setStatus(r.getStatus()).setOrderNotifyUrl(r.getOrderNotifyUrl()).setRefundNotifyUrl(r.getRefundNotifyUrl());payApps.put(id,value);return id;});
        when(apps.getApp(anyLong())).thenAnswer(i->payApps.get(i.getArgument(0)));
        doAnswer(i->{PayAppUpdateReqVO r=i.getArgument(0);payApps.get(r.getId()).setOrderNotifyUrl(r.getOrderNotifyUrl()).setRefundNotifyUrl(r.getRefundNotifyUrl());return null;}).when(apps).updateApp(any());
        when(channels.createChannel(any())).thenAnswer(i->{PayChannelCreateReqVO r=i.getArgument(0);long id=sequence.incrementAndGet();var config=json.readValue(r.getConfig(),WxPayClientConfig.class);try(var factory=jakarta.validation.Validation.buildDefaultValidatorFactory()){config.validate(factory.getValidator());}var value=new PayChannelDO().setId(id).setAppId(r.getAppId()).setCode(r.getCode()).setStatus(r.getStatus()).setFeeRate(r.getFeeRate()).setConfig(config);value.setTenantId(1L);payChannels.put(id,value);return id;});
        when(channels.getChannel(anyLong())).thenAnswer(i->payChannels.get(i.getArgument(0)));
        doAnswer(i->{PayChannelUpdateReqVO r=i.getArgument(0);payChannels.get(r.getId()).setConfig(json.readValue(r.getConfig(),WxPayClientConfig.class)).setFeeRate(r.getFeeRate()).setStatus(r.getStatus());return null;}).when(channels).updateChannel(any());
        service=new TicketPaymentSettingsService(db,crypto,apps,channels,json);service.initialize();ReflectionTestUtils.setField(service,"simulatedPayment",true);
        var binding=mock(TicketPaymentBinding.class);when(binding.resolve(anyString(),any(),anyBoolean())).thenAnswer(i->"qgq_"+i.getArgument(0));
        var catalog=new TicketCatalogService(db,binding);
        first=catalog.saveChannel(new TicketRequests.Channel(null,"第一小程序",APP,null,null,"","#17805C",true));
        second=catalog.saveChannel(new TicketRequests.Channel(null,"第二小程序",OTHER,null,null,"","#17805C",true));
    }
    @AfterEach void clear(){TenantContextHolder.clear();}
    TicketPaymentSettingsService.MerchantUpdate update(long revision,String api,String cert,String key,String pub) {
        return new TicketPaymentSettingsService.MerchantUpdate(revision,"统一商户",MCH,BASE,0.6,api,cert,key,"PUB_KEY_ID_12345678",pub);
    }
    Map<String,Object> ready(){return service.save(update(0,API_KEY,certificate,privateKey,publicKey));}
    Map<String,Object> activate(long revision) {
        return tx.execute(t->service.save(new TicketPaymentSettingsService.MerchantUpdate(revision,"统一商户",MCH,BASE,0.6,"","","","","",true)));
    }
    PayChannelDO associated(long program){var row=db.one("SELECT pay_channel_id FROM ticket_payment_binding WHERE tenant_id=1 AND channel_id=?",program);return payChannels.get(number(row,"payChannelId"));}
    @Test void emptyConfigurationIsSafeAndDoesNotCreateAMasterKey() {
        var result=service.settings();assertFalse((Boolean)result.get("ready"));assertTrue((Boolean)result.get("simulated"));assertFalse(Files.exists(temporary.resolve("payment.key")));verifyNoInteractions(apps,channels);
    }
    @Test void credentialsAreEncryptedAndNeverReturnedBySettings() throws Exception {
        var result=ready();assertTrue((Boolean)result.get("ready"));String response=json.writeValueAsString(result);
        assertFalse(response.contains(API_KEY));assertFalse(response.contains("BEGIN PRIVATE KEY"));assertFalse(response.contains("BEGIN CERTIFICATE"));assertEquals("3039",result.get("certificateSerial"));
        String stored=string(db.one("SELECT encrypted_config FROM ticket_payment_merchant WHERE tenant_id=1"),"encryptedConfig");assertFalse(stored.contains(API_KEY));assertFalse(stored.contains("PRIVATE KEY"));assertEquals(32,Files.size(temporary.resolve("payment.key")));
    }
    @Test void blankReplacementFieldsKeepSavedCredentialsAndSimulation() {
        ready();var changed=service.save(update(1,"","","",""));assertTrue((Boolean)changed.get("ready"));assertTrue((Boolean)changed.get("simulated"));assertEquals(2L,((Number)changed.get("revision")).longValue());verifyNoInteractions(apps,channels);
    }
    @Test void partialDraftCanBeSavedButCannotBeAssociated() {
        var saved=service.save(update(0,"","","",""));assertFalse((Boolean)saved.get("ready"));assertThrows(RuntimeException.class,()->service.connect(new TicketPaymentSettingsService.Connect(first,1L)));verifyNoInteractions(apps,channels);
    }
    @Test void rejectsMalformedKeysExpiredCertificatesAndMismatchedPrivateKeys() throws Exception {
        assertThrows(RuntimeException.class,()->service.save(update(0,"short",certificate,privateKey,publicKey)));
        assertThrows(RuntimeException.class,()->service.save(update(0,API_KEY,cert(pair,Instant.now().minusSeconds(86400*20),Instant.now().minusSeconds(86400)),privateKey,publicKey)));
        var generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);var otherKey=pem("PRIVATE KEY",generator.generateKeyPair().getPrivate().getEncoded());
        assertThrows(RuntimeException.class,()->service.save(update(0,API_KEY,certificate,otherKey,publicKey)));
        assertEquals("",string(db.one("SELECT encrypted_config FROM ticket_payment_merchant WHERE tenant_id=1"),"encryptedConfig"));
    }
    @Test void revisionsPreventOverwritingAnotherAdministratorsConfiguration() {
        ready();assertThrows(RuntimeException.class,()->service.save(update(0,"","","","")));assertThrows(RuntimeException.class,()->service.connect(new TicketPaymentSettingsService.Connect(first,0L)));
    }
    @Test void separateMiniProgramsUseIndependentChannelsAndTheSameEncryptedMerchant() throws Exception {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));service.connect(new TicketPaymentSettingsService.Connect(second,1L));
        var one=associated(first);var two=associated(second);assertNotEquals(one.getId(),two.getId());assertNotEquals(one.getAppId(),two.getAppId());
        for(var c:List.of(one,two)){var managed=(WxPayClientConfig)c.getConfig();assertEquals(MCH,managed.getMchId());assertEquals(1L,managed.getCredentialRef());assertNull(managed.getApiV3Key());assertNull(managed.getPrivateKeyContent());assertFalse(json.writeValueAsString(managed).contains(API_KEY));}
        var full=(WxPayClientConfig)service.resolve(one);assertEquals(APP,full.getAppId());assertEquals(API_KEY,full.getApiV3Key());assertEquals(privateKey,full.getPrivateKeyContent());assertNull(full.getCredentialRef());
        assertEquals(1,db.list("SELECT tenant_id FROM ticket_payment_merchant").size());
    }
    @Test void connectRetriesDoNotDuplicateApplicationsAndPaymentChannels() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));service.connect(new TicketPaymentSettingsService.Connect(first,1L));assertEquals(1,payApps.size());assertEquals(1,payChannels.size());
    }
    @Test void merchantCannotBeChangedAfterAssociationAndCallbackUpdatesAreConsistent() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));
        assertThrows(RuntimeException.class,()->service.save(new TicketPaymentSettingsService.MerchantUpdate(1L,"other","1000000002",BASE,0.6,"","","","","")));
        service.save(new TicketPaymentSettingsService.MerchantUpdate(1L,"统一商户",MCH,"https://new.example.com",0.5,"","","","",""));
        var channel=associated(first);assertEquals("https://new.example.com",((WxPayClientConfig)channel.getConfig()).getNotifyBaseUrl());assertEquals("https://new.example.com/admin-api/ticket/notify-refund",payApps.get(channel.getAppId()).getRefundNotifyUrl());
        assertDoesNotThrow(()->service.resolve(channel));
    }
    @Test void existingPaymentApplicationsAreNotSilentlyReplaced() {
        ready();payApps.put(5L,new PayAppDO().setId(5L).setAppKey("qgq_"+APP));assertThrows(RuntimeException.class,()->service.connect(new TicketPaymentSettingsService.Connect(first,1L)));verify(channels,never()).createChannel(any());
    }
    @Test void tenantIsolationAppliesToSettingsAndInternalCredentialResolution() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));var channel=associated(first);
        TenantContextHolder.setTenantId(2L);assertThrows(RuntimeException.class,service::settings);assertThrows(RuntimeException.class,()->service.resolve(channel));
        TenantContextHolder.clear();assertThrows(RuntimeException.class,()->service.resolve(channel));TenantContextHolder.setIgnore(true);assertDoesNotThrow(()->service.resolve(channel));
    }
    @Test void alteredMiniProgramMetadataCannotResolveAnotherCredential() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));var c=associated(first);var config=(WxPayClientConfig)c.getConfig();config.setAppId(OTHER);assertThrows(RuntimeException.class,()->service.resolve(c));
    }
    @Test void missingMasterKeyNeverGeneratesANewKeyOverExistingCiphertext() throws Exception {
        ready();Files.delete(temporary.resolve("payment.key"));assertThrows(RuntimeException.class,service::settings);assertThrows(RuntimeException.class,()->crypto.encrypt("{}",1));assertFalse(Files.exists(temporary.resolve("payment.key")));
    }
    @Test void managedConfigIsResolvedOnlyForTheGatewayAndFailsClosedWithoutProvider() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));var channel=associated(first);var gateway=new PayChannelServiceImpl();var mapper=mock(PayChannelMapper.class);when(mapper.selectById(channel.getId())).thenReturn(channel);ReflectionTestUtils.setField(gateway,"payChannelMapper",mapper);
        var factory=mock(PayClientFactory.class);ReflectionTestUtils.setField(gateway,"payClientFactory",factory);
        assertThrows(RuntimeException.class,()->gateway.getPayClient(channel.getId()));verifyNoInteractions(factory);
        var beans=new DefaultListableBeanFactory();beans.registerSingleton("ticketPayment",service);ReflectionTestUtils.setField(gateway,"configProviders",beans.getBeanProvider(PayChannelConfigProvider.class));gateway.getPayClient(channel.getId());
        verify(factory).createOrUpdatePayClient(eq(channel.getId()),eq("wx_lite"),argThat(config->config instanceof WxPayClientConfig wx && API_KEY.equals(wx.getApiV3Key()) && wx.getCredentialRef()==null));
        assertNull(((WxPayClientConfig)gateway.getChannel(channel.getId()).getConfig()).getApiV3Key());
    }
    @Test void managedNotificationsUseTheConfiguredHttpsDomainAndOriginalGatewayRoutes() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));var channel=associated(first);var orders=new PayOrderServiceImpl();var refunds=new PayRefundServiceImpl();
        assertEquals(BASE+"/admin-api/pay/notify/order/"+channel.getId(),ReflectionTestUtils.invokeMethod(orders,"genChannelOrderNotifyUrl",channel));assertEquals(BASE+"/admin-api/pay/notify/refund/"+channel.getId(),ReflectionTestUtils.invokeMethod(refunds,"genChannelRefundNotifyUrl",channel));
        var properties=new PayProperties();properties.setOrderNotifyUrl("https://legacy.example.com/order");ReflectionTestUtils.setField(orders,"payProperties",properties);((WxPayClientConfig)channel.getConfig()).setCredentialRef(null);assertEquals("https://legacy.example.com/order/"+channel.getId(),ReflectionTestUtils.invokeMethod(orders,"genChannelOrderNotifyUrl",channel));
    }
    @Test void callbackDomainRejectsCredentialsPathsAndLocalAddresses() {
        for(String invalid:List.of("http://example.com","https://user:password@example.com","https://example.com/private","https://127.0.0.1","https://example.com:8080","https://example.com?secret=1"))assertThrows(RuntimeException.class,()->TicketPaymentSettingsService.baseUrl(invalid));
        assertEquals("https://admin.example.com",TicketPaymentSettingsService.baseUrl(BASE+"/"));
    }
    @Test void anExistingServerMerchantCannotBeSilentlyChangedBySavingANewProfile() {
        ReflectionTestUtils.setField(service,"legacyMerchantId","1000000002");
        assertEquals("1000000002",service.settings().get("merchantId"));
        assertTrue((Boolean)service.settings().get("merchantLocked"));
        assertThrows(RuntimeException.class,()->service.save(update(0,API_KEY,certificate,privateKey,publicKey)));
        assertEquals(0,db.list("SELECT tenant_id FROM ticket_payment_merchant").size());
    }
    @Test void requestAndErrorLoggingRemoveMerchantSecrets() throws Exception {
        var method=cn.iocoder.yudao.module.ticket.controller.admin.AdminTicketPaymentController.class.getMethod("save",TicketPaymentSettingsService.MerchantUpdate.class);
        var annotation=method.getAnnotation(cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog.class);
        assertFalse(annotation.requestEnable());assertFalse(annotation.responseEnable());
        var payload=json.writeValueAsString(update(0,API_KEY,certificate,privateKey,publicKey));
        String sanitized=cn.iocoder.yudao.framework.apilog.core.filter.ApiAccessLogFilter.sanitizeJson(payload,annotation.sanitizeKeys());
        assertFalse(sanitized.contains(API_KEY));assertFalse(sanitized.contains("BEGIN PRIVATE KEY"));assertFalse(sanitized.contains("BEGIN CERTIFICATE"));
        assertTrue(sanitized.contains("merchantName"));
    }
    @Test void explicitActivationIsPersistentAndSurvivesAnOldSimulationEnvironmentFlag() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));service.connect(new TicketPaymentSettingsService.Connect(second,1L));
        assertTrue((Boolean)service.settings().get("canActivate"));assertTrue(service.isSimulated());
        assertFalse((Boolean)activate(1).get("simulated"));
        var restarted=new TicketPaymentSettingsService(db,crypto,apps,channels,json);ReflectionTestUtils.setField(restarted,"simulatedPayment",true);restarted.initialize();
        assertFalse(restarted.isSimulated());assertFalse((Boolean)restarted.settings().get("simulated"));
        assertFalse((Boolean)restarted.save(update(2,"","","","")).get("simulated"));
    }
    @Test void activationWithAnUnassociatedEnabledProgramRollsBackAndNamesTheMissingProgram() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));
        var state=service.settings();assertFalse((Boolean)state.get("canActivate"));assertTrue(state.get("activationBlockers").toString().contains("第二小程序"));
        assertThrows(RuntimeException.class,()->activate(1));assertTrue(service.isSimulated());
        assertEquals(1L,number(db.one("SELECT revision FROM ticket_payment_merchant WHERE tenant_id=1"),"revision"));
        assertTrue(db.list("SELECT * FROM ticket_payment_mode").isEmpty());
    }
    @Test void disabledUnassociatedProgramsDoNotBlockActivationButDisabledPaymentChannelsDo() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));db.update("UPDATE ticket_channel SET enabled=false WHERE id=?",second);
        associated(first).setStatus(1);assertFalse((Boolean)service.settings().get("canActivate"));assertThrows(RuntimeException.class,()->activate(1));assertTrue(service.isSimulated());
        associated(first).setStatus(0);assertFalse((Boolean)activate(1).get("simulated"));
    }
    @Test void activationRejectsChangedMerchantLinksAndStaleRevisions() {
        ready();service.connect(new TicketPaymentSettingsService.Connect(first,1L));service.connect(new TicketPaymentSettingsService.Connect(second,1L));
        assertThrows(RuntimeException.class,()->activate(0));assertTrue(service.isSimulated());
        db.update("UPDATE ticket_channel SET pay_app_key='another_app' WHERE id=?",second);
        assertFalse((Boolean)service.settings().get("canActivate"));assertThrows(RuntimeException.class,()->activate(1));assertTrue(service.isSimulated());
    }
    @Test void incompleteCredentialsAndNoEnabledProgramsCannotEnableRealPayment() {
        service.save(update(0,"","","",""));assertThrows(RuntimeException.class,()->activate(1));assertTrue(service.isSimulated());
        service.save(update(1,API_KEY,certificate,privateKey,publicKey));db.update("UPDATE ticket_channel SET enabled=false WHERE tenant_id=1");
        assertThrows(RuntimeException.class,()->activate(2));assertTrue(service.isSimulated());
    }
}
