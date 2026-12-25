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

/** An independent payment application per (mini-program, merchant). Never repurpose a payment channel. */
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
            Boolean activateRealPayment, @Pattern(regexp="new|[1-9][0-9]{5,19}") String profileId) {
        public MerchantUpdate(Long revision,String merchantName,String merchantId,String publicBaseUrl,Double feeRate,
                String apiV3Key,String merchantCertificate,String privateKeyContent,String publicKeyId,String publicKeyContent,Boolean activateRealPayment) {
            this(revision,merchantName,merchantId,publicBaseUrl,feeRate,apiV3Key,merchantCertificate,privateKeyContent,publicKeyId,publicKeyContent,activateRealPayment,null);
        }
        public MerchantUpdate(Long revision,String merchantName,String merchantId,String publicBaseUrl,Double feeRate,
                String apiV3Key,String merchantCertificate,String privateKeyContent,String publicKeyId,String publicKeyContent) {
            this(revision,merchantName,merchantId,publicBaseUrl,feeRate,apiV3Key,merchantCertificate,privateKeyContent,publicKeyId,publicKeyContent,false);
        }
        @Override public String toString(){return "MerchantUpdate[redacted]";}
    }
    public record Connect(@NotNull Long channelId,@NotNull @Min(0) Long revision,
            @Pattern(regexp="[1-9][0-9]{5,19}") String merchantId,@Min(0) Long expectedPaymentChannelId) {
        public Connect(Long channelId,Long revision){this(channelId,revision,null,null);}
    }
    public record Material(String merchantId,String apiV3Key,String merchantCertificate,String privateKeyContent,String publicKeyId,String publicKeyContent) {
        @Override public String toString(){return "Material[redacted]";}
    }
    @PostConstruct public void initialize() {
        db.update("CREATE TABLE IF NOT EXISTS ticket_payment_merchant (tenant_id BIGINT NOT NULL PRIMARY KEY,merchant_name VARCHAR(80) NOT NULL DEFAULT '',mch_id VARCHAR(32) NOT NULL DEFAULT '',public_base_url VARCHAR(255) NOT NULL DEFAULT '',fee_rate DOUBLE NOT NULL DEFAULT 0.6,encrypted_config MEDIUMTEXT NOT NULL,revision BIGINT NOT NULL DEFAULT 0,updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
        db.update("CREATE TABLE IF NOT EXISTS ticket_payment_binding (tenant_id BIGINT NOT NULL,channel_id BIGINT NOT NULL,pay_app_id BIGINT NOT NULL,pay_channel_id BIGINT NOT NULL,appid VARCHAR(32) NOT NULL,mch_id VARCHAR(32) NOT NULL,created_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,PRIMARY KEY(tenant_id,channel_id),UNIQUE KEY uk_ticket_pay_channel(tenant_id,pay_channel_id))");
        // Keep the original merchant and active bindings intact on upgrade.
        db.update("CREATE TABLE IF NOT EXISTS ticket_payment_profile (tenant_id BIGINT NOT NULL,mch_id VARCHAR(32) NOT NULL,merchant_name VARCHAR(80) NOT NULL,public_base_url VARCHAR(255) NOT NULL,fee_rate DOUBLE NOT NULL,encrypted_config MEDIUMTEXT NOT NULL,revision BIGINT NOT NULL,updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,PRIMARY KEY(tenant_id,mch_id))");
        db.update("CREATE TABLE IF NOT EXISTS ticket_payment_route (tenant_id BIGINT NOT NULL,channel_id BIGINT NOT NULL,pay_app_id BIGINT NOT NULL,pay_channel_id BIGINT NOT NULL,appid VARCHAR(32) NOT NULL,mch_id VARCHAR(32) NOT NULL,PRIMARY KEY(tenant_id,channel_id,mch_id),UNIQUE KEY uk_route_payment(tenant_id,pay_channel_id))");
        db.update("CREATE TABLE IF NOT EXISTS ticket_payment_mode (tenant_id BIGINT NOT NULL PRIMARY KEY,simulated BOOLEAN NOT NULL,updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
    }
    /** Legacy deployments retain their mode until an administrator explicitly enables real payment. */
    public boolean isSimulated() {
        var saved=db.list("SELECT simulated FROM ticket_payment_mode WHERE tenant_id=?",db.tenant());
        return saved.isEmpty()?simulatedPayment:Boolean.TRUE.equals(saved.get(0).get("simulated"));
    }
    private List<Map<String,Object>> rows(long tenant){return db.list("SELECT * FROM ticket_payment_merchant WHERE tenant_id=?",tenant);}
    private Map<String,Object> profile(long tenant,String id) {
        var primary=db.one("SELECT * FROM ticket_payment_merchant WHERE tenant_id=?",tenant);
        if(id.equals(string(primary,"mchId")))return primary;
        return db.one("SELECT * FROM ticket_payment_profile WHERE tenant_id=? AND mch_id=?",tenant,id);
    }
    // The active route may also have been used before. UNION deduplicates it on switch-back.
    private static final String ROUTES="(SELECT tenant_id,channel_id,pay_app_id,pay_channel_id,appid,mch_id FROM ticket_payment_binding WHERE tenant_id=? "+
            "UNION SELECT tenant_id,channel_id,pay_app_id,pay_channel_id,appid,mch_id FROM ticket_payment_route WHERE tenant_id=?) routes";
    private String appKey(String appid,String merchant,String primary) {
        return "qgq_"+appid+(merchant.equals(primary)?"":"_"+merchant);
    }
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
        if(cert!=null && freshCertificate) {
            String subject=cert.getSubjectX500Principal().getName();
            var cn=java.util.regex.Pattern.compile("(?:^|,)CN=([0-9]{6,20})(?:,|$)").matcher(subject);
            if(cn.find())require(cn.group(1).equals(value.merchantId()),"商户API证书与商户号不匹配");
        }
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
    private Map<String,Object> describe(Map<String,Object> row,long tenant) {
        Material value=row.isEmpty()?new Material(Objects.toString(legacyMerchantId,""),"","","","",""):material(row,tenant);
        String url=row.isEmpty()?Objects.toString(defaultBaseUrl,""):string(row,"publicBaseUrl");
        Map<String,Object> result=new LinkedHashMap<>();
        result.put("merchantLocked",!row.isEmpty() || !value.merchantId().isBlank());
        result.put("revision",row.isEmpty()?0:number(row,"revision"));result.put("merchantName",string(row,"merchantName"));
        result.put("merchantId",value.merchantId());result.put("publicBaseUrl",url);result.put("feeRate",row.getOrDefault("feeRate",0.6));
        result.put("apiV3KeyConfigured",!value.apiV3Key().isEmpty());result.put("certificateConfigured",!value.merchantCertificate().isEmpty());
        result.put("privateKeyConfigured",!value.privateKeyContent().isEmpty());result.put("publicKeyConfigured",!value.publicKeyContent().isEmpty());result.put("publicKeyId",value.publicKeyId());
        result.put("certificateSerial",value.merchantCertificate().isEmpty()?"":TicketPaymentMaterial.serial(TicketPaymentMaterial.certificate(value.merchantCertificate())));
        result.put("certificateExpiresAt",value.merchantCertificate().isEmpty()?null:TicketPaymentMaterial.certificate(value.merchantCertificate()).getNotAfter().toInstant().toString());
        List<String> missing=blockers(value,url);result.put("blockers",missing);result.put("ready",missing.isEmpty());
        return result;
    }
    @Transactional(readOnly=true)
    public Map<String,Object> settings() {
        long tenant=db.tenant();
        var primary=rows(tenant);
        var first=describe(primary.isEmpty()?Map.of():primary.get(0),tenant);
        var merchants=new LinkedHashMap<String,Map<String,Object>>();
        if(!primary.isEmpty())merchants.put(string(first,"merchantId"),first);
        for(var row:db.list("SELECT * FROM ticket_payment_profile WHERE tenant_id=? ORDER BY merchant_name,mch_id",tenant))
            merchants.put(string(row,"mchId"),describe(row,tenant));
        var result=new LinkedHashMap<>(first);
        result.put("merchants",new ArrayList<>(merchants.values()));
        result.put("simulated",isSimulated());
        var bindings=db.list("SELECT * FROM ticket_payment_binding WHERE tenant_id=?",tenant);
        List<Map<String,Object>> programs=db.list("SELECT id,name,appid,pay_app_key,enabled FROM ticket_channel WHERE tenant_id=? ORDER BY id DESC",tenant);
        List<String> activationBlockers=new ArrayList<>();
        if(programs.stream().noneMatch(p->Boolean.TRUE.equals(p.get("enabled"))))activationBlockers.add("请先添加并启用小程序");
        for(var program:programs) {
            var binding=bindings.stream().filter(b->number(b,"channelId")==number(program,"id")).findFirst();
            String mch=binding.map(b->string(b,"mchId")).orElse("");
            var selected=merchants.getOrDefault(mch,Map.of());
            String url=string(selected,"publicBaseUrl");
            program.put("merchantId",mch);
            program.put("merchantName",string(selected,"merchantName"));
            String problem=binding.isEmpty()?"未关联收款商户":!Boolean.TRUE.equals(selected.get("ready"))?"请检查关联商户的资料与证书":
                    programProblem(program,binding.get(),mch,url,string(first,"merchantId"));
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
    private String programProblem(Map<String,Object> program,Map<String,Object> binding,String merchant,String url,String primary) {
        if(binding==null)return "未关联收款商户";
        var channel=channels.getChannel(number(binding,"payChannelId"));var app=apps.getApp(number(binding,"payAppId"));
        if(channel==null || app==null || !Integer.valueOf(0).equals(channel.getStatus()) || !Integer.valueOf(0).equals(app.getStatus()))return "支付应用或渠道未启用";
        String appid=string(program,"appid");long tenant=db.tenant();
        if(!Objects.equals(channel.getTenantId(),tenant) || !Objects.equals(channel.getAppId(),app.getId()) || !"wx_lite".equals(channel.getCode())
                || !appKey(appid,merchant,primary).equals(app.getAppKey()) || !string(program,"payAppKey").equals(app.getAppKey())
                || !appid.equals(string(binding,"appid")) || !merchant.equals(string(binding,"mchId"))
                || !(channel.getConfig() instanceof WxPayClientConfig wx) || !Objects.equals(wx.getCredentialRef(),tenant)
                || !appid.equals(wx.getAppId()) || !merchant.equals(wx.getMchId()) || !url.equals(wx.getNotifyBaseUrl()))return "收款关联不匹配，请重新核对";
        return "";
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> save(MerchantUpdate request) {
        long tenant=db.tenant();String url=baseUrl(request.publicBaseUrl());
        require(request.merchantName()!=null && !request.merchantName().isBlank() && request.merchantName().length()<=80,"请填写商户名称");
        require(request.merchantId()!=null && request.merchantId().matches("[1-9][0-9]{5,19}"),"请填写正确的微信支付商户号");
        require(request.feeRate()!=null && Double.isFinite(request.feeRate()) && request.feeRate()>=0 && request.feeRate()<=100,"请填写0至100之间的商户费率");
        // Requests without a profile identifier are from the original single-merchant form.
        if(legacyMerchantId!=null && !legacyMerchantId.isBlank() && !legacyMerchantId.equals(request.merchantId())) {
            var original=rows(tenant);
            require(!original.isEmpty() && request.profileId()!=null && !string(original.get(0),"mchId").equals(request.profileId()),
                    "服务器已有收款商户号，请先核对原商户");
        }
        try{db.update("INSERT INTO ticket_payment_merchant(tenant_id,encrypted_config) SELECT ?,'' WHERE NOT EXISTS(SELECT 1 FROM ticket_payment_merchant WHERE tenant_id=?)",tenant,tenant);}catch(DuplicateKeyException ignored){}
        var root=db.one("SELECT * FROM ticket_payment_merchant WHERE tenant_id=? FOR UPDATE",tenant);
        String primary=string(root,"mchId"),id=request.merchantId();
        boolean adding="new".equals(request.profileId());
        boolean extra=adding || (request.profileId()!=null && !primary.equals(request.profileId()));
        Map<String,Object> row=root;
        if(adding) {
            require(!Boolean.TRUE.equals(request.activateRealPayment()),"新增商户时不能同时启用真实支付");
            require(!primary.isEmpty(),"请先保存首个商户");
            require(!primary.equals(id) && db.list("SELECT mch_id FROM ticket_payment_profile WHERE tenant_id=? AND mch_id=?",tenant,id).isEmpty(),"该商户号已存在，请选择已有商户");
            row=Map.of("revision",0L);
        } else if(extra) {
            require(id.equals(request.profileId()),"如需更换商户号，请新增商户后切换关联");
            row=profile(tenant,id);
        } else {
            require(primary.isEmpty() || primary.equals(id),"原商户号不可覆盖，请新增商户后切换关联");
        }
        require(request.revision()!=null && request.revision()==number(row,"revision"),"支付配置已被更新，请重新加载后保存");
        var bindings=db.list("SELECT * FROM "+ROUTES+" WHERE mch_id=?",tenant,tenant,id);
        Material previous=material(row,tenant);
        Material next=new Material(request.merchantId(),keep(request.apiV3Key(),previous.apiV3Key()),keep(request.merchantCertificate(),previous.merchantCertificate()),
                keep(request.privateKeyContent(),previous.privateKeyContent()),keep(request.publicKeyId(),previous.publicKeyId()),keep(request.publicKeyContent(),previous.publicKeyContent()));
        validateProvided(next,request.merchantCertificate()!=null && !request.merchantCertificate().isBlank());
        String encrypted;try{encrypted=crypto.encrypt(json.writeValueAsString(next),tenant);}catch(Exception error){throw new IllegalStateException("支付配置加密保存失败");}
        if(!bindings.isEmpty())require(blockers(next,url).isEmpty(),"已关联或用于历史订单的商户必须保留完整有效的支付资料");
        if(adding) {
            db.update("INSERT INTO ticket_payment_profile(tenant_id,mch_id,merchant_name,public_base_url,fee_rate,encrypted_config,revision) VALUES(?,?,?,?,?,?,1)",
                    tenant,id,request.merchantName().trim(),url,request.feeRate(),encrypted);
        } else if(extra) {
            db.update("UPDATE ticket_payment_profile SET merchant_name=?,public_base_url=?,fee_rate=?,encrypted_config=?,revision=revision+1 WHERE tenant_id=? AND mch_id=?",
                    request.merchantName().trim(),url,request.feeRate(),encrypted,tenant,id);
        } else db.update("UPDATE ticket_payment_merchant SET merchant_name=?,mch_id=?,public_base_url=?,fee_rate=?,encrypted_config=?,revision=revision+1,updated_at=CURRENT_TIMESTAMP WHERE tenant_id=?",
                request.merchantName().trim(),request.merchantId(),url,request.feeRate(),encrypted,tenant);
        for(var binding:bindings)updateManaged(binding,next,url,request.feeRate(),primary);
        if(Boolean.TRUE.equals(request.activateRealPayment()) || (!bindings.isEmpty() && !isSimulated())) {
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
    private void updateManaged(Map<String,Object> binding,Material value,String url,double fee,String primary) {
        long tenant=db.tenant();var channel=channels.getChannel(number(binding,"payChannelId"));var app=apps.getApp(number(binding,"payAppId"));
        require(channel!=null && app!=null && Objects.equals(channel.getTenantId(),tenant) && Objects.equals(channel.getAppId(),app.getId())
                && appKey(string(binding,"appid"),value.merchantId(),primary).equals(app.getAppKey()) && "wx_lite".equals(channel.getCode())
                && channel.getConfig() instanceof WxPayClientConfig wx && Objects.equals(wx.getCredentialRef(),tenant)
                && string(binding,"appid").equals(wx.getAppId()) && string(binding,"mchId").equals(wx.getMchId()),"关联支付配置已变更，请先核对原配置");
        var update=new PayChannelUpdateReqVO();update.setId(channel.getId());update.setAppId(app.getId());update.setStatus(channel.getStatus());update.setFeeRate(fee);update.setRemark(channel.getRemark());
        update.setConfig(encode(managed(value,string(binding,"appid"),url,tenant)));channels.updateChannel(update);
        var appUpdate=new PayAppUpdateReqVO();appUpdate.setId(app.getId());appUpdate.setName(app.getName());appUpdate.setAppKey(app.getAppKey());appUpdate.setStatus(app.getStatus());appUpdate.setRemark(app.getRemark());
        appUpdate.setOrderNotifyUrl(url+"/admin-api/ticket/notify-paid");appUpdate.setRefundNotifyUrl(url+"/admin-api/ticket/notify-refund");apps.updateApp(appUpdate);
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> connect(Connect request) {
        long tenant=db.tenant();
        var root=db.one("SELECT * FROM ticket_payment_merchant WHERE tenant_id=? FOR UPDATE",tenant);
        String primary=string(root,"mchId");
        String target=Objects.requireNonNullElse(request.merchantId(),primary);
        var row=target.equals(primary)?root:profile(tenant,target);
        require(request.revision()!=null && request.revision()==number(row,"revision"),"商户配置已更新，请重新加载后关联");
        Material value=material(row,tenant);
        String url=string(row,"publicBaseUrl");
        require(blockers(value,url).isEmpty(),"请先补齐商户资料、密钥与有效证书");
        var program=db.one("SELECT * FROM ticket_channel WHERE tenant_id=? AND id=? FOR UPDATE",tenant,request.channelId());
        String appid=string(program,"appid");
        var existing=db.list("SELECT * FROM ticket_payment_binding WHERE tenant_id=? AND channel_id=? FOR UPDATE",tenant,request.channelId());
        long current=existing.isEmpty()?0:number(existing.get(0),"payChannelId");
        if(request.merchantId()!=null || request.expectedPaymentChannelId()!=null)
            require(Objects.equals(request.expectedPaymentChannelId(),current),"收款关联已变更，请刷新后确认");
        if(existing.isEmpty()) {
            require(db.list("SELECT id FROM ticket_order WHERE tenant_id=? AND channel_id=? AND simulated_payment=false LIMIT 1",tenant,request.channelId()).isEmpty(),"此小程序已有真实支付订单，请先核对原收款配置");
        } else {
            var old=existing.get(0);
            String prior=string(old,"mchId");
            require(appid.equals(string(old,"appid")) && appKey(appid,prior,primary).equals(string(program,"payAppKey")),"原支付应用与小程序不匹配，请先核对");
            if(prior.equals(target)){
                updateManaged(old,value,url,((Number)row.get("feeRate")).doubleValue(),primary);
                return settings();
            }
            require(request.merchantId()!=null && request.expectedPaymentChannelId()!=null,"请明确选择要切换的商户，并确认原关联");
            // Preserve old payment IDs and credentials for pending payments, callbacks and refunds.
            var history=db.list("SELECT * FROM ticket_payment_route WHERE tenant_id=? AND channel_id=? AND mch_id=?",tenant,request.channelId(),prior);
            if(history.isEmpty()) {
                db.update("INSERT INTO ticket_payment_route(tenant_id,channel_id,pay_app_id,pay_channel_id,appid,mch_id) SELECT tenant_id,channel_id,pay_app_id,pay_channel_id,appid,mch_id FROM ticket_payment_binding WHERE tenant_id=? AND channel_id=?",tenant,request.channelId());
            } else {
                require(number(history.get(0),"payChannelId")==current && number(history.get(0),"payAppId")==number(old,"payAppId")
                        && appid.equals(string(history.get(0),"appid")),"历史收款渠道不匹配");
            }
        }
        String key=appKey(appid,target,primary);
        var priorRoutes=db.list("SELECT * FROM ticket_payment_route WHERE tenant_id=? AND channel_id=? AND mch_id=?",tenant,request.channelId(),target);
        long appId,paymentId;
        if(priorRoutes.isEmpty()) {
            var created=createRoute(program,key,value,url,((Number)row.get("feeRate")).doubleValue(),tenant);
            appId=created.appId();paymentId=created.channelId();
        } else {
            var route=priorRoutes.get(0);
            appId=number(route,"payAppId");paymentId=number(route,"payChannelId");
        }
        if(existing.isEmpty()) {
            db.update("INSERT INTO ticket_payment_binding(tenant_id,channel_id,pay_app_id,pay_channel_id,appid,mch_id) VALUES(?,?,?,?,?,?)",tenant,request.channelId(),appId,paymentId,appid,target);
        } else {
            require(db.update("UPDATE ticket_payment_binding SET pay_app_id=?,pay_channel_id=?,mch_id=?,created_at=CURRENT_TIMESTAMP WHERE tenant_id=? AND channel_id=? AND pay_channel_id=?",
                    appId,paymentId,target,tenant,request.channelId(),current)==1,"收款关联已发生变化");
        }
        db.update("UPDATE ticket_channel SET pay_app_key=? WHERE tenant_id=? AND id=?",key,tenant,request.channelId());
        program.put("payAppKey",key);
        var binding=db.one("SELECT * FROM ticket_payment_binding WHERE tenant_id=? AND channel_id=?",tenant,request.channelId());
        String problem=programProblem(program,binding,target,url,primary);
        require(problem.isEmpty(),problem);
        return settings();
    }
    private record PaymentRoute(long appId,long channelId) {}
    private PaymentRoute createRoute(Map<String,Object> program,String key,Material value,String url,double fee,long tenant) {
        String appid=string(program,"appid");
        require(apps.getAppList().stream().noneMatch(app->key.equals(app.getAppKey())),"此小程序已有同名支付应用，请先核对原收款配置");
        var app=new PayAppCreateReqVO();app.setAppKey(key);app.setName(string(program,"name")+"收款");app.setStatus(0);app.setRemark("千古情小程序收款");app.setOrderNotifyUrl(url+"/admin-api/ticket/notify-paid");app.setRefundNotifyUrl(url+"/admin-api/ticket/notify-refund");
        long appId=apps.createApp(app);
        var channel=new PayChannelCreateReqVO();channel.setAppId(appId);channel.setCode("wx_lite");channel.setStatus(0);channel.setFeeRate(fee);channel.setRemark("由微信支付设置管理");channel.setConfig(encode(managed(value,appid,url,tenant)));
        return new PaymentRoute(appId,channels.createChannel(channel));
    }
    /** Never let editing a program re-discover another merchant's historical channel. */
    public String managedKey(String appid,String priorKey,boolean enabled) {
        long tenant=db.tenant();
        var matches=db.list("SELECT * FROM ticket_payment_binding WHERE tenant_id=? AND appid=?",tenant,appid);
        if(matches.isEmpty())return null;
        require(matches.size()==1,"小程序收款关联不唯一");
        var binding=matches.get(0);
        String id=string(binding,"mchId");
        String primary=merchantId("");
        String key=appKey(appid,id,primary);
        require(key.equals(priorKey),"当前支付应用与商户不匹配");
        if(enabled) {
            var row=profile(tenant,id);
            String url=string(row,"publicBaseUrl");
            require(blockers(material(row,tenant),url).isEmpty(),"请核对商户支付资料");
            String problem=programProblem(Map.of("appid",appid,"payAppKey",key),binding,id,url,primary);
            require(problem.isEmpty(),problem);
        }
        return key;
    }
    public void validatePayment(PayChannelDO channel,String appid,String key,boolean historical) {
        long tenant=db.tenant();
        var binding=historical
                ? db.one("SELECT * FROM "+ROUTES+" WHERE appid=? AND pay_channel_id=? AND pay_app_id=?",
                    tenant,tenant,appid,channel.getId(),channel.getAppId())
                : db.one("SELECT * FROM ticket_payment_binding WHERE tenant_id=? AND appid=? AND pay_channel_id=? AND pay_app_id=?",
                    tenant,appid,channel.getId(),channel.getAppId());
        String mch=string(binding,"mchId");
        require(key.equals(appKey(appid,mch,merchantId(""))) && channel.getConfig() instanceof WxPayClientConfig wx
                && Objects.equals(channel.getTenantId(),tenant) && Objects.equals(wx.getCredentialRef(),tenant)
                && mch.equals(wx.getMchId()) && appid.equals(wx.getAppId()),"支付渠道与收款商户不匹配");
    }
    @Override public boolean supports(PayChannelDO channel){return "wx_lite".equals(channel.getCode()) && channel.getConfig() instanceof WxPayClientConfig wx && wx.getCredentialRef()!=null;}
    @Override public PayClientConfig resolve(PayChannelDO channel) {
        require(supports(channel) && channel.getTenantId()!=null && channel.getTenantId()==platformTenant,"支付渠道归属不正确");
        long tenant=channel.getTenantId();Long current=TenantContextHolder.getTenantId();
        require(current!=null ? current==tenant : TenantContextHolder.isIgnore(),"当前租户不能读取此支付配置");
        var reference=(WxPayClientConfig)channel.getConfig();require(Objects.equals(reference.getCredentialRef(),tenant),"支付凭据与租户不匹配");
        var binding=db.one("SELECT * FROM "+ROUTES+" WHERE pay_channel_id=? AND pay_app_id=?",tenant,tenant,channel.getId(),channel.getAppId());
        var row=profile(tenant,string(binding,"mchId"));Material value=material(row,tenant);String url=string(row,"publicBaseUrl");
        require(string(binding,"appid").equals(reference.getAppId()) && value.merchantId().equals(reference.getMchId())
                && value.merchantId().equals(string(binding,"mchId")) && url.equals(reference.getNotifyBaseUrl()),"支付渠道、小程序与商户配置不匹配");
        require(blockers(value,url).isEmpty(),"支付配置尚未补齐或证书已过期，请联系管理员");
        var config=managed(value,reference.getAppId(),url,tenant);config.setCredentialRef(null);config.setApiV3Key(value.apiV3Key());config.setPrivateKeyContent(value.privateKeyContent());config.setPublicKeyContent(value.publicKeyContent());return config;
    }
}
