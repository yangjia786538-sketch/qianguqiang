package cn.iocoder.yudao.module.ticket.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

@Service
public class TicketCatalogService {
    private final TicketStore db;
    private final TicketPaymentBinding paymentBinding;
    public TicketCatalogService(TicketStore db, TicketPaymentBinding paymentBinding) { this.db=db; this.paymentBinding=paymentBinding; }

    @org.springframework.beans.factory.annotation.Autowired private TicketHomeService home;

    public Map<String,Object> catalog(String appid) {
        Map<String,Object> channel = db.channel(appid);
        long id = number(channel,"id");
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("channel", Map.of("name",string(channel,"name"),"appid",appid,
                "bannerUrl",string(channel,"bannerUrl"),"themeColor",string(channel,"themeColor")));
        if(home!=null) result.put("home",home.published(channel));
        result.put("today",TicketScheduleService.now().toLocalDate().toString());
        result.put("simulatedPayment",paymentBinding.isSimulated());
        result.put("calendarBatchSize",TicketScheduleService.CALENDAR_BATCH_SIZE);
        result.put("products", db.list("SELECT p.id,p.name,p.cover_url,p.description,p.session_label,g.id AS goods_id,g.name AS goods_name,CASE WHEN g.id IS NULL THEN p.map_url ELSE g.map_url END AS map_url,CASE WHEN g.id IS NULL THEN p.seat_map_url ELSE g.seat_map_url END AS seat_map_url,p.price,p.stock-p.held-p.sold AS available,p.scheduled,p.area_name,p.unit,p.adult_count,p.discount_count,p.eligibility,p.experience,(SELECT MIN(s.price) FROM ticket_schedule s WHERE s.tenant_id=p.tenant_id AND s.product_id=p.id AND s.channel_id=p.channel_id AND s.enabled=true AND s.sale_end_at>? AND s.stock>s.held+s.sold) AS from_price FROM ticket_product p LEFT JOIN ticket_goods_variant v ON v.tenant_id=p.tenant_id AND v.channel_id=p.channel_id AND v.product_id=p.id AND v.active=true LEFT JOIN ticket_goods g ON g.tenant_id=v.tenant_id AND g.channel_id=v.channel_id AND g.id=v.goods_id WHERE p.tenant_id=? AND p.channel_id=? AND p.enabled=true ORDER BY p.id", java.sql.Timestamp.valueOf(TicketScheduleService.now()),db.tenant(),id));
        @SuppressWarnings("unchecked") var tickets=(List<Map<String,Object>>)result.get("products");
        var salesByGoods=new HashMap<Long,String>();
        for(var goods:db.list("SELECT id,sales_text FROM ticket_goods WHERE tenant_id=? AND channel_id=?",db.tenant(),id)) salesByGoods.put(number(goods,"id"),string(goods,"salesText"));
        for(var product:tickets) product.put("salesText",product.get("goodsId") instanceof Number goodsId ? salesByGoods.getOrDefault(goodsId.longValue(),"") : "");
        for(var product:tickets) product.put("refundPolicy",TicketRefundService.policy(db,id,number(product,"id")));
        result.put("supports",db.list("SELECT id,name,kind,contact_value AS `value` FROM ticket_support WHERE tenant_id=? AND channel_id=? AND enabled=true AND kind IN ('PHONE','NATIVE') ORDER BY sort_order,id",db.tenant(),id));
        return result;
    }
    public List<Map<String,Object>> channels() {
        return db.list("SELECT id,name,appid,secret_env,pay_app_key,banner_url,theme_color,map_url,enabled FROM ticket_channel WHERE tenant_id=? ORDER BY id DESC",db.tenant());
    }
    public Map<String,Object> paymentMode() { return Map.of("simulated",paymentBinding.isSimulated()); }
    @Transactional(rollbackFor=Exception.class)
    public long saveChannel(TicketRequests.Channel r) {
        var old=r.id()==null ? null : db.one("SELECT * FROM ticket_channel WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),r.id());
        if(old!=null) require(r.appid().equals(old.get("appid")),"AppID 创建后不可修改，请新增小程序");
        // Daily settings must never reset an existing custom credential reference.
        String secretEnv=old==null ? r.secretEnv() : string(old,"secretEnv");
        if(secretEnv==null || secretEnv.isBlank()) secretEnv="QGQ_WX_SECRET_"+r.appid().toUpperCase(Locale.ROOT);
        String priorKey=old==null ? r.payAppKey() : string(old,"payAppKey");
        String payAppKey=paymentBinding.resolve(r.appid(),priorKey,Boolean.TRUE.equals(r.enabled()));
        if (r.id()==null) { long created=db.insert("INSERT INTO ticket_channel(tenant_id,name,appid,secret_env,pay_app_key,banner_url,theme_color,enabled) VALUES(?,?,?,?,?,?,?,?)",
                db.tenant(),r.name(),r.appid(),secretEnv,payAppKey,Objects.toString(r.bannerUrl(),""),Objects.toString(r.themeColor(),"#A52A2A"),r.enabled());
            if(r.mapUrl()!=null) db.update("UPDATE ticket_channel SET map_url=? WHERE tenant_id=? AND id=?",r.mapUrl(),db.tenant(),created); return created; }
        db.update("UPDATE ticket_channel SET name=?,secret_env=?,pay_app_key=?,banner_url=?,theme_color=?,enabled=? WHERE tenant_id=? AND id=?",
                r.name(),secretEnv,payAppKey,Objects.toString(r.bannerUrl(),""),Objects.toString(r.themeColor(),"#A52A2A"),r.enabled(),db.tenant(),r.id());
        if(r.mapUrl()!=null) db.update("UPDATE ticket_channel SET map_url=? WHERE tenant_id=? AND id=?",r.mapUrl(),db.tenant(),r.id());
        return r.id();
    }
    public List<Map<String,Object>> products(long channelId) {
        return db.list("SELECT id,channel_id,name,cover_url,description,session_label,price,stock,held,sold,enabled,scheduled,area_name,unit,adult_count,discount_count,eligibility,experience,map_url,seat_map_url FROM ticket_product p WHERE tenant_id=? AND channel_id=? AND NOT EXISTS (SELECT 1 FROM ticket_goods_variant v WHERE v.tenant_id=p.tenant_id AND v.product_id=p.id) ORDER BY id", db.tenant(),channelId);
    }
    static void validateMapUrl(String value) {
        require(value==null || (value.length()<=500 && value.matches(TicketRequests.IMAGE_URL)),"请上传图片或使用有效的 HTTPS 图片地址");
    }
    @Transactional(rollbackFor=Exception.class)
    public long saveProduct(TicketRequests.Product r) {
        validateMapUrl(r.mapUrl()); validateMapUrl(r.seatMapUrl());
        db.one("SELECT id FROM ticket_channel WHERE tenant_id=? AND id=?",db.tenant(),r.channelId());
        int adults=r.adultCount()==null?1:r.adultCount(), discounts=r.discountCount()==null?0:r.discountCount();
        require(adults>=0 && discounts>=0 && adults+discounts>=1 && adults+discounts<=20,"每份套餐须包含1至20位游客");
        require(discounts==0 || (r.eligibility()!=null&&!r.eligibility().isBlank()),"含优待游客的套餐请填写适用条件和凭证要求");
        boolean scheduled=Boolean.TRUE.equals(r.scheduled()); String unit=Objects.toString(r.unit(),"张");
        require(Set.of("张","套").contains(unit),"销售单位应为张或套");
        if(scheduled && Boolean.TRUE.equals(r.enabled())) {
            require(r.id()!=null && !db.list("SELECT id FROM ticket_schedule WHERE tenant_id=? AND channel_id=? AND product_id=? AND enabled=true AND sale_end_at>? AND stock>held+sold LIMIT 1",
                    db.tenant(),r.channelId(),r.id(),java.sql.Timestamp.valueOf(TicketScheduleService.now())).isEmpty(),"请先保存票档并设置有余票的日期和场次，再上架");
        }
        long id;
        if(r.id()==null) id=db.insert("INSERT INTO ticket_product(tenant_id,channel_id,name,cover_url,description,session_label,price,stock,enabled) VALUES(?,?,?,?,?,?,?,?,?)",
                db.tenant(),r.channelId(),r.name(),Objects.toString(r.coverUrl(),""),r.description(),r.sessionLabel(),r.price(),r.stock(),r.enabled());
        else {
        id=r.id();
        var old=db.one("SELECT * FROM ticket_product WHERE tenant_id=? AND channel_id=? AND id=? FOR UPDATE",db.tenant(),r.channelId(),id);
        require(Boolean.TRUE.equals(old.get("scheduled"))==scheduled || db.list("SELECT id FROM ticket_order WHERE tenant_id=? AND product_id=? LIMIT 1",db.tenant(),id).isEmpty(),"已有订单的票档不能切换销售模式，请新增票档");
        require(r.stock()>=number(old,"held")+number(old,"sold"),"总库存不能小于已占用与已售之和");
        db.update("UPDATE ticket_product SET name=?,cover_url=?,description=?,session_label=?,price=?,stock=?,enabled=? WHERE tenant_id=? AND channel_id=? AND id=?",
                r.name(),Objects.toString(r.coverUrl(),""),r.description(),r.sessionLabel(),r.price(),r.stock(),r.enabled(),db.tenant(),r.channelId(),id);
        }
        db.update("UPDATE ticket_product SET scheduled=?,area_name=?,unit=?,adult_count=?,discount_count=?,eligibility=?,experience=? WHERE tenant_id=? AND channel_id=? AND id=?",scheduled,Objects.toString(r.areaName(),""),unit,adults,discounts,Objects.toString(r.eligibility(),""),Objects.toString(r.experience(),""),db.tenant(),r.channelId(),id);
        if(r.mapUrl()!=null) db.update("UPDATE ticket_product SET map_url=? WHERE tenant_id=? AND channel_id=? AND id=?",r.mapUrl(),db.tenant(),r.channelId(),id);
        if(r.seatMapUrl()!=null) db.update("UPDATE ticket_product SET seat_map_url=? WHERE tenant_id=? AND channel_id=? AND id=?",r.seatMapUrl(),db.tenant(),r.channelId(),id);
        return id;
    }
    public List<Map<String,Object>> supports(long channelId) {
        return db.list("SELECT id,channel_id,name,kind,contact_value AS `value`,sort_order,enabled FROM ticket_support WHERE tenant_id=? AND channel_id=? AND kind IN ('PHONE','NATIVE') ORDER BY sort_order,id",db.tenant(),channelId);
    }
    public long saveSupport(TicketRequests.Support r) {
        db.one("SELECT id FROM ticket_channel WHERE tenant_id=? AND id=?",db.tenant(),r.channelId());
        require(r.kind()!=null && Set.of("PHONE","NATIVE").contains(r.kind()),"客服仅支持电话和微信在线客服");
        String value=r.kind().equals("PHONE")?Objects.toString(r.value(),"").trim():"";
        require(!r.kind().equals("PHONE") || value.matches("[+0-9 -]{5,30}"),"客服电话格式不正确");
        if(r.id()==null) return db.insert("INSERT INTO ticket_support(tenant_id,channel_id,name,kind,contact_value,sort_order,enabled) VALUES(?,?,?,?,?,?,?)",
                db.tenant(),r.channelId(),r.name(),r.kind(),value,r.sortOrder(),r.enabled());
        require(db.update("UPDATE ticket_support SET name=?,kind=?,contact_value=?,sort_order=?,enabled=? WHERE tenant_id=? AND channel_id=? AND id=?",
                r.name(),r.kind(),value,r.sortOrder(),r.enabled(),db.tenant(),r.channelId(),r.id())==1,"客服不存在");
        return r.id();
    }
}
