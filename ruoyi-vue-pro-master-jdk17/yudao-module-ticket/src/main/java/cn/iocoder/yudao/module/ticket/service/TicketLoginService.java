package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.framework.common.enums.TerminalEnum;
import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import cn.iocoder.yudao.module.system.service.oauth2.OAuth2TokenService;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import cn.iocoder.yudao.module.system.enums.oauth2.OAuth2ClientConstants;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.data.redis.core.StringRedisTemplate;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

@Service
public class TicketLoginService {
    @org.springframework.beans.factory.annotation.Autowired private TicketWechatCredentialService credentials;
    private final TicketStore db;
    private final OAuth2TokenService tokens;
    private final StringRedisTemplate redis;
    private final MemberUserService members;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8)).build();
    public TicketLoginService(TicketStore db, OAuth2TokenService tokens, StringRedisTemplate redis, MemberUserService members) { this.db=db; this.tokens=tokens; this.redis=redis; this.members=members; }

    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> login(TicketRequests.Login r, String ip) {
        var c=db.channel(r.appid());
        // A bounded Redis counter prevents the public code-exchange endpoint from being a free proxy.
        String key="qgq:login:"+db.tenant()+":"+r.appid()+":"+ip;
        Long attempts=redis.opsForValue().increment(key);
        if(Long.valueOf(1).equals(attempts)) redis.expire(key,Duration.ofMinutes(1));
        require(attempts!=null && attempts<=30,"登录过于频繁，请稍后重试");
        String secret=credentials.resolve(c);
        require(secret!=null && !secret.isBlank(),"此小程序尚未配置微信登录凭据");
        Map<?,?> wx;
        try {
            URI uri=URI.create("https://api.weixin.qq.com/sns/jscode2session?appid="+r.appid()+"&secret="+encode(secret)+"&js_code="+encode(r.code())+"&grant_type=authorization_code");
            var response=http.send(HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).GET().build(),HttpResponse.BodyHandlers.ofString());
            require(response.statusCode()==200,"微信登录服务暂不可用");
            wx=JsonUtils.parseObject(response.body(),Map.class);
        } catch (Exception e) {
            // Never log the request URL: it contains the AppSecret and a one-time login code.
            throw cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0(400,"微信登录失败，请重试");
        }
        require(wx!=null && wx.get("openid") instanceof String,"微信登录凭证无效或已过期");
        String openid=(String)wx.get("openid");
        db.one("SELECT id FROM ticket_channel WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),number(c,"id"));
        var existing=db.list("SELECT id FROM ticket_identity WHERE tenant_id=? AND channel_id=? AND openid=?",db.tenant(),number(c,"id"),openid);
        if(existing.isEmpty()) {
            var member=members.createUser(null,null,ip,TerminalEnum.WECHAT_MINI_PROGRAM.getTerminal());
            db.update("INSERT INTO ticket_identity(id,tenant_id,channel_id,openid) VALUES(?,?,?,?)",member.getId(),db.tenant(),number(c,"id"),openid);
        }
        var identity=db.one("SELECT id FROM ticket_identity WHERE tenant_id=? AND channel_id=? AND openid=?",db.tenant(),number(c,"id"),openid);
        require(members.getUser(number(identity,"id")).getStatus()==0,"此账号已停用");
        var token=tokens.createAccessToken(number(identity,"id"),UserTypeEnum.MEMBER.getValue(),OAuth2ClientConstants.CLIENT_ID_DEFAULT,Collections.emptyList());
        return Map.of("accessToken",token.getAccessToken(),"expiresTime",token.getExpiresTime(),"appid",r.appid());
    }
    private static String encode(String text) { return URLEncoder.encode(text,StandardCharsets.UTF_8); }
}
