package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.module.member.service.user.MemberUserService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Duration;
import java.util.Map;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

@Service
public class TicketProfileService {
    private final TicketStore db;
    private final TicketWechatPhoneClient wechat;
    private final MemberUserService members;
    private final StringRedisTemplate redis;
    private final TicketAgreementService agreements;
    public TicketProfileService(TicketStore db,TicketWechatPhoneClient wechat,MemberUserService members,StringRedisTemplate redis,TicketAgreementService agreements) {
        this.agreements=agreements;
        this.db=db; this.wechat=wechat; this.members=members; this.redis=redis;
    }
    private Map<String,Object> identity(String appid,long buyer) {
        var channel=db.channel(appid);
        var identity=db.one("SELECT id,mobile,country_code FROM ticket_identity WHERE tenant_id=? AND channel_id=? AND id=?",
                db.tenant(),number(channel,"id"),buyer);
        var member=members.getUser(buyer);
        require(member!=null && Integer.valueOf(0).equals(member.getStatus()),"此账号已停用");
        return identity;
    }
    public Map<String,Object> profile(String appid,long buyer) {
        var identity=identity(appid,buyer); String mobile=string(identity,"mobile");
        String masked=mobile.isEmpty()?"":mobile.length()>7 ? mobile.substring(0,3)+"****"+mobile.substring(mobile.length()-4)
                : mobile.substring(0,1)+"****"+mobile.substring(mobile.length()-1);
        return Map.of("appid",appid,"phoneBound",!mobile.isEmpty(),"mobileMasked",masked);
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> bind(String appid,long buyer,String code,Long agreementVersion,Boolean accepted) {
        require(code!=null&&!code.isBlank()&&code.length()<=256,"请先点击按钮授权手机号");
        identity(appid,buyer); // Check ownership before consuming any one-time WeChat code.
        agreements.validateConsent(appid,agreementVersion,accepted);
        String key="qgq:phone:"+db.tenant()+":"+appid+":"+buyer;
        Long attempts=redis.opsForValue().increment(key);
        if(Long.valueOf(1).equals(attempts)) redis.expire(key,Duration.ofMinutes(1));
        require(attempts!=null&&attempts<=5,"授权操作过于频繁，请稍后重试");
        var channel=db.channel(appid);
        var phone=wechat.exchange(channel,code);
        agreements.record(number(channel,"id"),buyer,agreementVersion,accepted);
        // Preserve the existing identity and order ownership. Never merge accounts by mobile.
        require(db.update("UPDATE ticket_identity SET mobile=?,country_code=?,phone_verified_at=CURRENT_TIMESTAMP WHERE tenant_id=? AND channel_id=? AND id=?",
                phone.number(),phone.countryCode(),db.tenant(),number(channel,"id"),buyer)==1,"当前小程序账号不存在");
        return profile(appid,buyer);
    }
}
