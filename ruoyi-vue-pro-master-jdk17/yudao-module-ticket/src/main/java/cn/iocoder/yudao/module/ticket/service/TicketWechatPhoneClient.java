package cn.iocoder.yudao.module.ticket.service;

import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.api.impl.WxMaServiceImpl;
import cn.binarywang.wx.miniapp.config.impl.WxMaDefaultConfigImpl;
import org.springframework.stereotype.Component;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

/** Each AppID owns its SDK client and access-token cache; secrets never leave the server. */
@Component
public class TicketWechatPhoneClient {
    public record Phone(String number, String countryCode) { }
    private record Client(String secret, WxMaService service) { }
    @org.springframework.beans.factory.annotation.Autowired(required=false) private TicketWechatCredentialService credentials;
    private final Map<String,Client> clients=new ConcurrentHashMap<>();
    private final Function<String,String> secrets;
    private final BiFunction<String,String,WxMaService> factory;
    public TicketWechatPhoneClient() { this(System::getenv,TicketWechatPhoneClient::create); }
    TicketWechatPhoneClient(Function<String,String> secrets, BiFunction<String,String,WxMaService> factory) {
        this.secrets=secrets; this.factory=factory;
    }
    private static WxMaService create(String appid,String secret) {
        var config=new WxMaDefaultConfigImpl(); config.setAppid(appid); config.setSecret(secret);
        var service=new WxMaServiceImpl(); service.setWxMaConfig(config); return service;
    }
    public Phone exchange(Map<String,Object> channel,String code) {
        String appid=string(channel,"appid"), secret=credentials==null ? secrets.apply(string(channel,"secretEnv")) : credentials.resolve(channel);
        require(secret!=null&&!secret.isBlank(),"此小程序尚未配置微信登录凭据");
        Client client=clients.compute(appid,(key,old) -> old!=null&&secret.equals(old.secret()) ? old : new Client(secret,factory.apply(appid,secret)));
        try {
            var info=client.service().getUserService().getPhoneNumber(code);
            require(info!=null && info.getPurePhoneNumber()!=null && info.getPurePhoneNumber().matches("[0-9]{5,20}")
                    && info.getCountryCode()!=null && info.getCountryCode().matches("[0-9]{1,5}"),"微信未返回有效手机号");
            return new Phone(info.getPurePhoneNumber(),info.getCountryCode());
        } catch(Exception error) {
            // SDK errors may contain an access token or a one-time code. Never log or propagate them.
            throw cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0(400,
                    "手机号授权未完成，请重新授权；也可继续使用微信登录");
        }
    }
}
