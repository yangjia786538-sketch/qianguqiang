package cn.iocoder.yudao.module.ticket.service;

import org.springframework.stereotype.Service;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

/** A user is scoped to the mini program in which their WeChat identity was created. */
@Service
public class TicketUserService {
    private final TicketStore db;
    public TicketUserService(TicketStore db) { this.db=db; }
    public Map<String,Object> list(Long channelId,String keyword,int page,int pageSize) {
        return list(channelId,keyword,page,pageSize,false);
    }
    public Map<String,Object> list(Long channelId,String keyword,int page,int pageSize,boolean showMobile) {
        require(page>=1 && page<=10000 && Set.of(10,20,50).contains(pageSize),"分页参数不正确");
        String q=keyword==null?"":keyword.trim();
        require(q.length()<=60,"搜索内容不能超过60字");
        long tenant=db.tenant();
        List<Object> args=new ArrayList<>(List.of(tenant));
        String from=" FROM ticket_identity i JOIN member_user m ON m.id=i.id AND m.tenant_id=i.tenant_id AND m.deleted=false JOIN ticket_channel c ON c.id=i.channel_id AND c.tenant_id=i.tenant_id WHERE i.tenant_id=?";
        if(channelId!=null){from+=" AND i.channel_id=?";args.add(channelId);}
        if(!q.isEmpty()) {
            String pattern="%"+q.replace("!","!!").replace("%","!%").replace("_","!_")+"%";
            from+=" AND (CAST(i.id AS CHAR(30))=? OR m.nickname LIKE ? ESCAPE '!' OR i.mobile LIKE ? ESCAPE '!')";
            args.add(q);args.add(pattern);args.add(pattern);
        }
        long total=number(db.one("SELECT COUNT(*) AS total"+from,args.toArray()),"total");
        String stats=" FROM ticket_order o WHERE o.tenant_id=i.tenant_id AND o.channel_id=i.channel_id AND o.identity_id=i.id";
        String sql="SELECT i.id,i.channel_id,c.name AS channel_name,c.appid,m.nickname,i.mobile,m.status,m.create_time AS registered_at,"
            +"(SELECT COUNT(*)"+stats+") AS order_count,"
            +"(SELECT COALESCE(SUM(CASE WHEN o.paid_at IS NOT NULL AND o.simulated_payment=false THEN o.amount-CASE WHEN o.refund_status='SUCCESS' THEN o.refund_amount ELSE 0 END ELSE 0 END),0)"+stats+") AS paid_amount"+from+" ORDER BY m.create_time DESC,i.id DESC LIMIT ? OFFSET ?";
        args.add(pageSize);args.add((page-1)*pageSize);
        var rows=db.list(sql,args.toArray());
        if (!showMobile) for(var row:rows) {
            String mobile=string(row,"mobile");
            row.put("mobile",mobile.isBlank()?"":mobile.length()>=7?mobile.substring(0,3)+"****"+mobile.substring(mobile.length()-4):"****");
        }
        return Map.of("list",rows,"total",total);
    }
    public Map<String,Object> orders(long channelId,long userId,int page) {
        require(page>=1 && page<=10000,"页码不正确");
        long tenant=db.tenant();
        db.one("SELECT id FROM ticket_identity WHERE tenant_id=? AND channel_id=? AND id=?",tenant,channelId,userId);
        String where=" FROM ticket_order WHERE tenant_id=? AND channel_id=? AND identity_id=?";
        long total=number(db.one("SELECT COUNT(*) AS total"+where,tenant,channelId,userId),"total");
        // No OpenID, phone number, identity document or pickup code is exposed here.
        var rows=db.list("SELECT id,product_name,session_label,quantity,amount,status,picked_up,created_at,simulated_payment,refund_status,refund_amount"+where+" ORDER BY created_at DESC,id DESC LIMIT 20 OFFSET ?",tenant,channelId,userId,(page-1)*20);
        return Map.of("list",rows,"total",total);
    }
}
