package cn.iocoder.yudao.module.ticket.service;

import cn.binarywang.wx.miniapp.api.WxMaService;
import cn.binarywang.wx.miniapp.api.WxMaUserService;
import cn.binarywang.wx.miniapp.bean.WxMaPhoneNumberInfo;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TicketWechatPhoneClientTest {
    @Test void clientsAndTokenCachesAreAppScopedAndRefreshWhenSecretsChange() throws Exception {
        var secrets=new HashMap<>(Map.of("A","secret-A","B","secret-B"));
        var factoryCalls=new AtomicInteger(); var ids=new ArrayList<String>();
        var sdk=mock(WxMaService.class); var user=mock(WxMaUserService.class); var info=mock(WxMaPhoneNumberInfo.class);
        when(sdk.getUserService()).thenReturn(user); when(user.getPhoneNumber(anyString())).thenReturn(info);
        when(info.getPurePhoneNumber()).thenReturn("13800138000"); when(info.getCountryCode()).thenReturn("86");
        var client=new TicketWechatPhoneClient(secrets::get,(appid,secret)->{factoryCalls.incrementAndGet();ids.add(appid+":"+secret);return sdk;});
        Map<String,Object> a=Map.of("appid","wx1111111111111111","secretEnv","A"),b=Map.of("appid","wx2222222222222222","secretEnv","B");
        assertEquals("13800138000",client.exchange(a,"code1").number()); client.exchange(a,"code2"); client.exchange(b,"code3");
        assertEquals(2,factoryCalls.get());
        secrets.put("A","rotated-A"); client.exchange(a,"code4"); assertEquals(3,factoryCalls.get());
        assertEquals(List.of("wx1111111111111111:secret-A","wx2222222222222222:secret-B","wx1111111111111111:rotated-A"),ids);
    }
    @Test void remoteErrorsDoNotExposeCodesTokensOrSecrets() throws Exception {
        var sdk=mock(WxMaService.class); var user=mock(WxMaUserService.class);
        when(sdk.getUserService()).thenReturn(user); when(user.getPhoneNumber(anyString())).thenThrow(new RuntimeException("access_token=secret-token&code=private-code"));
        var client=new TicketWechatPhoneClient(key->"app-secret",(appid,secret)->sdk);
        var error=assertThrows(RuntimeException.class,()->client.exchange(Map.of("appid","wx1111111111111111","secretEnv","A"),"private-code"));
        assertFalse(error.toString().contains("secret-token")); assertFalse(error.toString().contains("private-code")); assertNull(error.getCause());
    }
    @Test void missingSecretDoesNotCreateAWechatClient() {
        var factoryCalls=new AtomicInteger();
        var client=new TicketWechatPhoneClient(key->null,(appid,secret)->{factoryCalls.incrementAndGet();return null;});
        assertThrows(RuntimeException.class,()->client.exchange(Map.of("appid","wx1111111111111111","secretEnv","A"),"code"));
        assertEquals(0,factoryCalls.get());
    }
}
