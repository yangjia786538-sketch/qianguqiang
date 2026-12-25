package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.require;

/** Links mini-programs to configured payment applications while preserving explicitly selected merchants. */
@Service
public class TicketPaymentBinding {
    private final PayAppService apps;
    private final PayChannelService channels;
    @Value("${qgq.ticket.merchant-id:}") private String merchantId;
    @Value("${qgq.ticket.simulated-payment:false}") private boolean simulatedPayment;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private TicketPaymentSettingsService paymentSettings;

    public TicketPaymentBinding(PayAppService apps, PayChannelService channels) {
        this.apps=apps; this.channels=channels;
    }

    public boolean isSimulated() { return paymentSettings==null?simulatedPayment:paymentSettings.isSimulated(); }

    public String resolve(String appid, String priorKey, boolean enabled) {
        // Preserve the real association so turning simulation off restores the usual validation.
        if(isSimulated()) return priorKey!=null && !priorKey.isBlank() ? priorKey : "qgq_"+appid;
        if(paymentSettings!=null) {
            String managed=paymentSettings.managedKey(appid,priorKey,enabled);
            if(managed!=null)return managed;
        }
        String merchantId=paymentSettings==null?this.merchantId:paymentSettings.merchantId(this.merchantId);
        Set<String> matches=new LinkedHashSet<>();
        if(merchantId!=null && !merchantId.isBlank()) {
            var activeApps=new LinkedHashMap<Long,String>();
            for(var app: apps.getAppList()) {
                if(Integer.valueOf(0).equals(app.getStatus()) && app.getId()!=null
                        && app.getAppKey()!=null && !app.getAppKey().isBlank()) activeApps.put(app.getId(),app.getAppKey());
            }
            if(!activeApps.isEmpty()) for(var channel: channels.getChannelListByAppIds(activeApps.keySet())) {
                if(Integer.valueOf(0).equals(channel.getStatus()) && "wx_lite".equals(channel.getCode())
                        && activeApps.containsKey(channel.getAppId()) && channel.getConfig() instanceof WxPayClientConfig config
                        && config.getCredentialRef()==null && appid.equals(config.getAppId()) && merchantId.equals(config.getMchId())) {
                    matches.add(activeApps.get(channel.getAppId()));
                }
            }
        }
        // Keep a working association rather than silently moving existing programs.
        if(priorKey!=null && matches.contains(priorKey)) return priorKey;
        if(matches.size()==1) return matches.iterator().next();
        require(!enabled, matches.isEmpty()
                ? "该小程序尚未完成商户收款接入，请先在微信支付设置完成接入，或暂不启用后保存"
                : "该小程序有多条启用的收款配置，请在微信支付设置中核对后再启用");
        // A disabled draft may exist before credentials and payment settings are ready.
        return priorKey!=null && !priorKey.isBlank() ? priorKey : "qgq_"+appid;
    }
}
