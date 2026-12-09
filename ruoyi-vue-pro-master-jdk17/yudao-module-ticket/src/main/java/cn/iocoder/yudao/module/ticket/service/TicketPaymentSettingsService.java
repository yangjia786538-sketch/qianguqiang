package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.tenant.core.context.TenantContextHolder;
import cn.iocoder.yudao.module.pay.controller.admin.app.vo.*;
import cn.iocoder.yudao.module.pay.controller.admin.channel.vo.*;
import cn.iocoder.yudao.module.pay.dal.dataobject.channel.PayChannelDO;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.PayClientConfig;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.validation.constraints.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.net.URI;
import java.security.cert.X509Certificate;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

/** One encrypted merchant profile, one independent payment application per mini-program. */
@Service
public class TicketPaymentSettingsService implements PayChannelConfigProvider {
    private final TicketStore db;
    private final TicketPaymentCrypto crypto;
    private final PayAppService apps;
    private final PayChannelService channels;
    private final ObjectMapper json;
    @Value("${qgq.ticket.simulated-payment:false}") private boolean simulatedPayment;
    @Value("${qgq.ticket.tenant-id:1}") private long platformTenant=1;
    @Value("${qgq.ticket.public-base-url:}") private String defaultBaseUrl="";
    @Value("${qgq.ticket.merchant-id:}") private String legacyMerchantId="";
    public TicketPaymentSettingsService(TicketStore db,TicketPaymentCrypto crypto,PayAppService apps,PayChannelService channels,ObjectMapper json) {
        this.db=db;this.crypto=crypto;this.apps=apps;this.channels=channels;this.json=json;
    }
    public record MerchantUpdate(@NotNull @Min(0) Long revision,@NotBlank @Size(max=80) String merchantName,
            @NotBlank @Pattern(regexp="[1-9][0-9]{5,19}") String merchantId,@NotBlank @Size(max=255) String publicBaseUrl,
            @NotNull @DecimalMin("0") @DecimalMax("100") Double feeRate,
            @Size(max=128) String apiV3Key,@Size(max=32768) String merchantCertificate,
            @Size(max=32768) String privateKeyContent,@Size(max=160) String publicKeyId,@Size(max=32768) String publicKeyContent,
            Boolean activateRealPayment) {
        public MerchantUpdate(Long revision,String merchantName,String merchantId,String publicBaseUrl,Double feeRate,
                String apiV3Key,String merchantCertificate,String privateKeyContent,String publicKeyId,String publicKeyContent) {
            this(revision,merchantName,merchantId,publicBaseUrl,feeRate,apiV3Key,merchantCertificate,privateKeyContent,publicKeyId,publicKeyContent,false);
        }
        @Override public String toString(){return "MerchantUpdate[redacted]";}
    }
    public record Connect(@NotNull Long channelId,@NotNull @Min(0) Long revision) { }
    public record Material(String merchantId,String apiV3Key,String merchantCertificate,String privateKeyContent,String publicKeyId,String publicKeyContent) {
        @Override public String toString(){return "Material[redacted]";}
    }
    @PostConstruct public void initialize() {
        db.update("CREATE TABLE IF NOT EXISTS ticket_payment_merchant (tenant_id BIGINT NOT NULL PRIMARY KEY,merchant_name VARCHAR(80) NOT NULL DEFAULT '',mch_id VARCHAR(32) NOT NULL DEFAULT '',public_base_url VARCHAR(255) NOT NULL DEFAULT '',fee_rate DOUBLE NOT NULL DEFAULT 0.6,encrypted_config MEDIUMTEXT NOT NULL,revision BIGINT NOT NULL DEFAULT 0,updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
        db.update("CREATE TABLE IF NOT EXISTS ticket_payment_binding (tenant_id BIGINT NOT NULL,channel_id BIGINT NOT NULL,pay_app_id BIGINT NOT NULL,pay_channel_id BIGINT NOT NULL,appid VARCHAR(32) NOT NULL,mch_id VARCHAR(32) NOT NULL,created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,PRIMARY KEY(tenant_id,channel_id),UNIQUE KEY uk_ticket_pay_channel(tenant_id,pay_channel_id))");
        db.update("CREATE TABLE IF NOT EXISTS ticket_payment_mode (tenant_id BIGINT NOT NULL PRIMARY KEY,simulated BOOLEAN NOT NULL,updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
    }
    /** Legacy deployments retain their mode until an administrator explicitly enables real payment. */
    public boolean isSimulated() {
        var saved=db.list("SELECT simulated FROM ticket_payment_mode WHERE tenant_id=?",db.tenant());
        return saved.isEmpty()?simulatedPayment:Boolean.TRUE.equals(saved.get(0).get("simulated"));
    }
    private List<Map<String,Object>> rows(long tenant){return db.list("SELECT * FROM ticket_payment_merchant WHERE tenant_id=?",tenant);}
    private Map<String,Object> profile(long tenant){return db.one("SELECT * FROM ticket_payment_merchant WHERE tenant_id=?",tenant);}
    private Material material(Map<String,Object> row,long tenant) {
        if(string(row,"encryptedConfig").isEmpty())return new Material(string(row,"mchId"),"","","","","");
        try {
            Material value=json.readValue(crypto.decrypt(string(row,"encryptedConfig"),tenant),Material.class);
            require(string(row,"mchId").equals(value.merchantId()),"商户信息与加密凭据不一致");return value;
        } catch(Exception error){throw new IllegalStateException("支付凭据读取失败，请检查支付密钥备份");}
    }
    public String merchantId(String fallback) {
        var rows=rows(db.tenant());return rows.isEmpty() || string(rows.get(0),"mchId").isEmpty() ? fallback : string(rows.get(0),"mchId");
    }
    static String baseUrl(String input) {
        try {
            URI uri=URI.create(input.trim());
            require("https".equals(uri.getScheme()) && uri.getHost()!=null && uri.getUserInfo()==null
                    && uri.getQuery()==null && uri.getFragment()==null && (uri.getPath().isEmpty() || uri.getPath().equals("/")),"请填写完整的HTTPS后台域名，不要带路径或账号信息");
            require(uri.getPort()==-1 || uri.getPort()==443,"支付回调域名请使用标准HTTPS端口");
            require(!Set.of("localhost","127.0.0.1","0.0.0.0","::1").contains(uri.getHost().toLowerCase(Locale.ROOT)),"支付回调不能使用本地地址");
            return "https://"+uri.getHost().toLowerCase(Locale.ROOT);
        }catch(Exception error){throw new IllegalArgumentException("请填写可公网访问的HTTPS后台域名，例如 https://admin.aigpt.cfd");}
    }
    private static String keep(String incoming,String saved){return incoming==null || incoming.isBlank() ? saved : incoming.trim().replace("\uFEFF","");}
    private void validateProvided(Material value,boolean freshCertificate) {
        if(!value.apiV3Key().isEmpty())require(value.apiV3Key().matches("[\\x21-\\x7E]{32}"),"APIv3密钥必须为32位英文字符");
        if(!value.publicKeyId().isEmpty())require(value.publicKeyId().matches("PUB_KEY_ID_[A-Za-z0-9_]{8,128}"),"微信支付公钥ID应以 PUB_KEY_ID_ 开头，请完整复制");
        X509Certificate cert=value.merchantCertificate().isEmpty()?null:TicketPaymentMaterial.certificate(value.merchantCertificate());
        var privateKey=value.privateKeyContent().isEmpty()?null:TicketPaymentMaterial.privateKey(value.privateKeyContent());
        if(!value.publicKeyContent().isEmpty())TicketPaymentMaterial.publicKey(value.publicKeyContent());
        if(cert!=null && privateKey!=null)TicketPaymentMaterial.match(cert,privateKey);
        if(cert!=null && freshCertificate)try{cert.checkValidity();}catch(Exception error){throw new IllegalArgumentException("商户API证书未生效或已过期，请重新下载有效证书");}
    }
    private List<String> blockers(Material value,String url) {
        List<String> missing=new ArrayList<>();
        if(value.merchantId().isBlank())missing.add("商户号");
        if(value.apiV3Key().isBlank())missing.add("APIv3密钥");
        if(value.merchantCertificate().isBlank())missing.add("商户API证书");
        if(value.privateKeyContent().isBlank())missing.add("商户API私钥");
        if(value.publicKeyId().isBlank())missing.add("微信支付公钥ID");
        if(value.publicKeyContent().isBlank())missing.add("微信支付公钥文件");
        try{baseUrl(url);}catch(Exception error){missing.add("有效的HTTPS后台域名");}
        try{validateProvided(value,true);}catch(Exception error){missing.add(error.getMessage());}
        return missing;
    }
    public Map<String,Object> settings() {
        long tenant=db.tenant();var profiles=rows(tenant);Map<String,Object> row=profiles.isEmpty()?Map.of():profiles.get(0);
        Material value=profiles.isEmpty()?new Material(Objects.toString(legacyMerchantId,""),"","","","",""):material(row,tenant);
        String url=profiles.isEmpty()?Objects.toString(defaultBaseUrl,""):string(row,"publicBaseUrl");
        Map<String,Object> result=new LinkedHashMap<>();result.put("simulated",isSimulated());
        result.put("revision",row.isEmpty()?0:number(row,"revision"));result.put("merchantName",string(row,"merchantName"));
        result.put("merchantId",value.merchantId());result.put("publicBaseUrl",url);result.put("feeRate",row.getOrDefault("feeRate",0.6));
        result.put("apiV3KeyConfigured",!value.apiV3Key().isEmpty());result.put("certificateConfigured",!value.merchantCertificate().isEmpty());
        result.put("privateKeyConfigured",!value.privateKeyContent().isEmpty());result.put("publicKeyConfigured",!value.publicKeyContent().isEmpty());result.put("publicKeyId",value.publicKeyId());
        result.put("certificateSerial",value.merchantCertificate().isEmpty()?"":TicketPaymentMaterial.serial(TicketPaymentMaterial.certificate(value.merchantCertificate())));
        result.put("certificateExpiresAt",value.merchantCertificate().isEmpty()?null:TicketPaymentMaterial.certificate(value.merchantCertificate()).getNotAfter().toInstant().toString());
        List<String> missing=blockers(value,url);result.put("blockers",missing);result.put("ready",missing.isEmpty());
        var bindings=db.list("SELECT * FROM ticket_payment_binding WHERE tenant_id=?",tenant);result.put("merchantLocked",!bindings.isEmpty() || (legacyMerchantId!=null && !legacyMerchantId.isBlank()));
        List<Map<String,Object>> programs=db.list("SELECT id,name,appid,pay_app_key,enabled FROM ticket_channel WHERE tenant_id=? ORDER BY id DESC",tenant);
        List<String> activationBlockers=new ArrayList<>(missing);
        if(programs.stream().noneMatch(p->Boolean.TRUE.equals(p.get("enabled"))))activationBlockers.add("请先添加并启用小程序");
        for(var program:programs) {
            var binding=bindings.stream().filter(b->number(b,"channelId")==number(program,"id")).findFirst();
            String problem=programProblem(program,binding.orElse(null),value,url);
            program.remove("payAppKey");program.put("associated",binding.isPresent());
            program.put("paymentStatus",binding.isPresent()?"READY":"UNCONFIGURED");
            if(binding.isPresent()) {
                long paymentId=number(binding.get(),"payChannelId");program.put("paymentChannelId",paymentId);
                if(!problem.isEmpty())program.put("paymentStatus","DISABLED");
                program.put("orderNotifyUrl",url+"/admin-api/pay/notify/order/"+paymentId);
                program.put("refundNotifyUrl",url+"/admin-api/pay/notify/refund/"+paymentId);
            }
            program.put("paymentProblem",problem);
            if(Boolean.TRUE.equals(program.get("enabled")) && !problem.isEmpty())activationBlockers.add(string(program,"name")+"："+problem);
        }
        result.put("programs",programs);result.put("activationBlockers",activationBlockers);result.put("canActivate",activationBlockers.isEmpty());return result;
    }
    private String programProblem(Map<String,Object> program,Map<String,Object> binding,Material value,String url) {
        if(binding==null)return "未关联收款商户";
        var channel=channels.getChannel(number(binding,"payChannelId"));var app=apps.getApp(number(binding,"payAppId"));
        if(channel==null || app==null || !Integer.valueOf(0).equals(channel.getStatus()) || !Integer.valueOf(0).equals(app.getStatus()))return "支付应用或渠道未启用";
        String appid=string(program,"appid");long tenant=db.tenant();
        if(!Objects.equals(channel.getTenantId(),tenant) || !Objects.equals(channel.getAppId(),app.getId()) || !"wx_lite".equals(channel.getCode())
                || !("qgq_"+appid).equals(app.getAppKey()) || !string(program,"payAppKey").equals(app.getAppKey())
                || !appid.equals(string(binding,"appid")) || !value.merchantId().equals(string(binding,"mchId"))
                || !(channel.getConfig() instanceof WxPayClientConfig wx) || !Objects.equals(wx.getCredentialRef(),tenant)
                || !appid.equals(wx.getAppId()) || !value.merchantId().equals(wx.getMchId()) || !url.equals(wx.getNotifyBaseUrl()))return "收款关联不匹配，请重新核对";
        return "";
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> save(MerchantUpdate request) {
        long tenant=db.tenant();String url=baseUrl(request.publicBaseUrl());
        require(request.merchantName()!=null && !request.merchantName().isBlank() && request.merchantName().length()<=80,"请填写商户名称");
        require(request.merchantId()!=null && request.merchantId().matches("[1-9][0-9]{5,19}"),"请填写正确的微信支付商户号");
        require(legacyMerchantId==null || legacyMerchantId.isBlank() || legacyMerchantId.equals(request.merchantId()),"服务器已有统一收款商户号，不能通过配置表单切换到其他商户");
        require(request.feeRate()!=null && Double.isFinite(request.feeRate()) && request.feeRate()>=0 && request.feeRate()<=100,"请填写0至100之间的商户费率");
        try{db.update("INSERT INTO ticket_payment_merchant(tenant_id,encrypted_config) SELECT ?,'' WHERE NOT EXISTS(SELECT 1 FROM ticket_payment_merchant WHERE tenant_id=?)",tenant,tenant);}catch(DuplicateKeyException ignored){}
        var row=db.one("SELECT * FROM ticket_payment_merchant WHERE tenant_id=? FOR UPDATE",tenant);
        require(request.revision()!=null && request.revision()==number(row,"revision"),"支付配置已被更新，请重新加载后保存");
        var bindings=db.list("SELECT * FROM ticket_payment_binding WHERE tenant_id=?",tenant);
        require(bindings.isEmpty() || request.merchantId().equals(string(row,"mchId")),"已有小程序关联该商户，不能直接更换商户号，请先核对历史支付与退款");
        Material previous=material(row,tenant);
        Material next=new Material(request.merchantId(),keep(request.apiV3Key(),previous.apiV3Key()),keep(request.merchantCertificate(),previous.merchantCertificate()),
                keep(request.privateKeyContent(),previous.privateKeyContent()),keep(request.publicKeyId(),previous.publicKeyId()),keep(request.publicKeyContent(),previous.publicKeyContent()));
        validateProvided(next,request.merchantCertificate()!=null && !request.merchantCertificate().isBlank());
        String encrypted;try{encrypted=crypto.encrypt(json.writeValueAsString(next),tenant);}catch(Exception error){throw new IllegalStateException("支付配置加密保存失败");}
        db.update("UPDATE ticket_payment_merchant SET merchant_name=?,mch_id=?,public_base_url=?,fee_rate=?,encrypted_config=?,revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE tenant_id=?",
                request.merchantName().trim(),request.merchantId(),url,request.feeRate(),encrypted,tenant);
        for(var binding:bindings)updateManaged(binding,next,url,request.feeRate());
        if(Boolean.TRUE.equals(request.activateRealPayment()) || !isSimulated()) {
            var checked=settings();var missing=(List<?>)checked.get("activationBlockers");
            require(missing.isEmpty(),"暂不能启用真实支付："+String.join("、",missing.stream().map(Object::toString).toList()));
        }
        if(Boolean.TRUE.equals(request.activateRealPayment())) {
            db.update("INSERT INTO ticket_payment_mode(tenant_id,simulated) SELECT ?,false WHERE NOT EXISTS(SELECT 1 FROM ticket_payment_mode WHERE tenant_id=?)",tenant,tenant);
            db.update("UPDATE ticket_payment_mode SET simulated=false,updated_at=CURRENT_TIMESTAMP WHERE tenant_id=?",tenant);
        }
        return settings();
    }
    private WxPayClientConfig managed(Material value,String appid,String url,long tenant) {
        var config=new WxPayClientConfig();config.setAppId(appid);config.setMchId(value.merchantId());config.setApiVersion("v3");config.setCredentialRef(tenant);config.setNotifyBaseUrl(url);
        config.setCertSerialNo(value.merchantCertificate().isBlank()?"":TicketPaymentMaterial.serial(TicketPaymentMaterial.certificate(value.merchantCertificate())));config.setPublicKeyId(value.publicKeyId());return config;
    }
    private String encode(WxPayClientConfig config){try{return json.writeValueAsString(config);}catch(Exception error){throw new IllegalStateException("支付渠道配置保存失败");}}
    private void updateManaged(Map<String,Object> binding,Material value,String url,double fee) {
        long tenant=db.tenant();var channel=channels.getChannel(number(binding,"payChannelId"));var app=apps.getApp(number(binding,"payAppId"));
        require(channel!=null && app!=null && Objects.equals(channel.getTenantId(),tenant) && Objects.equals(channel.getAppId(),app.getId())
                && ("qgq_"+string(binding,"appid")).equals(app.getAppKey())
                && channel.getConfig() instanceof WxPayClientConfig wx && Objects.equals(wx.getCredentialRef(),tenant)
                && string(binding,"appid").equals(wx.getAppId()) && string(binding,"mchId").equals(wx.getMchId()),"关联支付配置已变更，请先核对原配置");
        var update=new PayChannelUpdateReqVO();update.setId(channel.getId());update.setAppId(app.getId());update.setStatus(channel.getStatus());update.setFeeRate(fee);update.setRemark(channel.getRemark());
        update.setConfig(encode(managed(value,string(binding,"appid"),url,tenant)));channels.updateChannel(update);
        var appUpdate=new PayAppUpdateReqVO();appUpdate.setId(app.getId());appUpdate.setName(app.getName());appUpdate.setAppKey(app.getAppKey());appUpdate.setStatus(app.getStatus());appUpdate.setRemark(app.getRemark());
        appUpdate.setOrderNotifyUrl(url+"/admin-api/ticket/notify-paid");appUpdate.setRefundNotifyUrl(url+"/admin-api/ticket/notify-refund");apps.updateApp(appUpdate);
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> connect(Connect request) {
        long tenant=db.tenant();var row=db.one("SELECT * FROM ticket_payment_merchant WHERE tenant_id=? FOR UPDATE",tenant);
        require(request.revision()!=null && request.revision()==number(row,"revision"),"商户配置已更新，请重新加载后关联");
        Material value=material(row,tenant);String url=string(row,"publicBaseUrl");require(blockers(value,url).isEmpty(),"请先补齐商户资料、密钥与有效证书");
        var program=db.one("SELECT * FROM ticket_channel WHERE tenant_id=? AND id=? FOR UPDATE",tenant,request.channelId());
        String appid=string(program,"appid");var existing=db.list("SELECT * FROM ticket_payment_binding WHERE tenant_id=? AND channel_id=?",tenant,request.channelId());
        if(!existing.isEmpty()){updateManaged(existing.get(0),value,url,((Number)row.get("feeRate")).doubleValue());return settings();}
        String key="qgq_"+appid;
        require(apps.getAppList().stream().noneMatch(app->key.equals(app.getAppKey())),"此小程序已有支付应用，请先核对原收款配置，系统不会覆盖已有配置");
        // Never silently replace an existing real-payment association.
        require(db.list("SELECT id FROM ticket_order WHERE tenant_id=? AND channel_id=? AND simulated_payment=false LIMIT 1",tenant,request.channelId()).isEmpty(),"此小程序已有真实支付订单，请先核对原收款配置");
        var app=new PayAppCreateReqVO();app.setAppKey(key);app.setName(string(program,"name")+"收款");app.setStatus(0);app.setRemark("千古情统一商户配置");app.setOrderNotifyUrl(url+"/admin-api/ticket/notify-paid");app.setRefundNotifyUrl(url+"/admin-api/ticket/notify-refund");
        long appId=apps.createApp(app);
        var channel=new PayChannelCreateReqVO();channel.setAppId(appId);channel.setCode("wx_lite");channel.setStatus(0);channel.setFeeRate(((Number)row.get("feeRate")).doubleValue());channel.setRemark("由微信支付设置管理");channel.setConfig(encode(managed(value,appid,url,tenant)));
        long paymentId=channels.createChannel(channel);
        db.update("INSERT INTO ticket_payment_binding(tenant_id,channel_id,pay_app_id,pay_channel_id,appid,mch_id) VALUES(?,?,?,?,?,?)",tenant,request.channelId(),appId,paymentId,appid,value.merchantId());
        db.update("UPDATE ticket_channel SET pay_app_key=? WHERE tenant_id=? AND id=?",key,tenant,request.channelId());
        return settings();
    }
    @Override public boolean supports(PayChannelDO channel){return "wx_lite".equals(channel.getCode()) && channel.getConfig() instanceof WxPayClientConfig wx && wx.getCredentialRef()!=null;}
    @Override public PayClientConfig resolve(PayChannelDO channel) {
        require(supports(channel) && channel.getTenantId()!=null && channel.getTenantId()==platformTenant,"支付渠道归属不正确");
        long tenant=channel.getTenantId();Long current=TenantContextHolder.getTenantId();
        require(current!=null ? current==tenant : TenantContextHolder.isIgnore(),"当前租户不能读取此支付配置");
        var reference=(WxPayClientConfig)channel.getConfig();require(Objects.equals(reference.getCredentialRef(),tenant),"支付凭据与租户不匹配");
        var binding=db.one("SELECT * FROM ticket_payment_binding WHERE tenant_id=? AND pay_channel_id=? AND pay_app_id=?",tenant,channel.getId(),channel.getAppId());
        var row=profile(tenant);Material value=material(row,tenant);String url=string(row,"publicBaseUrl");
        require(string(binding,"appid").equals(reference.getAppId()) && value.merchantId().equals(reference.getMchId())
                && value.merchantId().equals(string(binding,"mchId")) && url.equals(reference.getNotifyBaseUrl()),"支付渠道、小程序与商户配置不匹配");
        require(blockers(value,url).isEmpty(),"支付配置尚未补齐或证书已过期，请联系管理员");
        var config=managed(value,reference.getAppId(),url,tenant);config.setCredentialRef(null);config.setApiV3Key(value.apiV3Key());config.setPrivateKeyContent(value.privateKeyContent());config.setPublicKeyContent(value.publicKeyContent());return config;
    }
}
