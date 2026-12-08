package cn.iocoder.yudao.module.ticket.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

/** A merchandising group keeps existing product and order identities intact. */
@Service
public class TicketGoodsService {
    private final TicketStore db;
    private final TicketCatalogService catalog;
    private final TicketScheduleService schedules;
    private final ObjectMapper json;
    public TicketGoodsService(TicketStore db, TicketCatalogService catalog, TicketScheduleService schedules, ObjectMapper json) {
        this.db=db; this.catalog=catalog; this.schedules=schedules; this.json=json;
    }
    public record Dimension(@NotBlank @Size(max=20) String name,
            @NotNull @Size(max=20) List<@NotBlank @Size(max=40) String> values) { }
    public record Variant(@NotEmpty @Size(max=4) List<@NotBlank @Size(max=40) String> values,
            @Min(1) @Max(100000000) int price, @Min(0) @Max(10000000) int stock,
            @NotNull Boolean enabled, @Pattern(regexp="张|套") String unit,
            @Min(0) @Max(20) int adultCount, @Min(0) @Max(20) int discountCount,
            @Size(max=2000) String eligibility) { }
    public record Save(Long id, @NotNull Long channelId, @NotBlank @Size(max=60) String name,
            @NotNull @Size(max=500) @Pattern(regexp=TicketRequests.IMAGE_URL) String coverUrl,
            @NotBlank @Size(max=2000) String description,
            @NotNull @Size(max=4) List<@Valid Dimension> dimensions,
            @NotNull @Size(max=200) List<@Valid Variant> variants,
            String startDate, String endDate, @Min(0) @Max(43200) int cutoffMinutes,
            @NotNull Boolean applySchedule, @NotNull Boolean overwrite, @NotNull Boolean enabled,
            @Size(max=500) @Pattern(regexp=TicketRequests.IMAGE_URL) String mapUrl,
            @Size(max=500) @Pattern(regexp=TicketRequests.IMAGE_URL) String seatMapUrl,
            @Size(max=12) String salesText) {
        public Save(Long id,Long channelId,String name,String coverUrl,String description,List<Dimension> dimensions,List<Variant> variants,String startDate,String endDate,int cutoffMinutes,Boolean applySchedule,Boolean overwrite,Boolean enabled) {
            this(id,channelId,name,coverUrl,description,dimensions,variants,startDate,endDate,cutoffMinutes,applySchedule,overwrite,enabled,null,null,null);
        }
        public Save(Long id,Long channelId,String name,String coverUrl,String description,List<Dimension> dimensions,List<Variant> variants,String startDate,String endDate,int cutoffMinutes,Boolean applySchedule,Boolean overwrite,Boolean enabled,String mapUrl,String seatMapUrl) {
            this(id,channelId,name,coverUrl,description,dimensions,variants,startDate,endDate,cutoffMinutes,applySchedule,overwrite,enabled,mapUrl,seatMapUrl,null);
        }
    }

    static String normalizeSalesText(String value) {
        if(value==null) return null;
        String text=value.trim();
        require(text.length()<=12 && (text.isEmpty() || text.matches("[0-9]{1,9}(?:\\.[0-9]{1,2})?万?\\+?")),"已售展示请填写数字，例如300+或1万+");
        return text;
    }

    private String encode(Object value) {
        try { return json.writeValueAsString(value); }
        catch(Exception e) { throw new IllegalArgumentException("规格无法保存",e); }
    }
    private Object decode(String value) {
        try { return json.readValue(value,new TypeReference<Object>(){}); }
        catch(Exception e) { throw new IllegalStateException("商品规格读取失败",e); }
    }
    public List<Map<String,Object>> list(long channelId) {
        var goods=db.list("SELECT id,channel_id,name,cover_url,description,dimensions,map_url,seat_map_url,sales_text,enabled FROM ticket_goods WHERE tenant_id=? AND channel_id=? ORDER BY id DESC",db.tenant(),channelId);
        for(var g:goods) {
            g.put("dimensions",decode(string(g,"dimensions")));
            var variants=db.list("SELECT v.spec_values,p.id,p.price,p.stock,v.variant_enabled AS enabled,p.unit,p.adult_count,p.discount_count,p.eligibility FROM ticket_goods_variant v JOIN ticket_product p ON p.id=v.product_id AND p.tenant_id=v.tenant_id AND p.channel_id=v.channel_id WHERE v.tenant_id=? AND v.channel_id=? AND v.goods_id=? AND v.active=true ORDER BY v.id",db.tenant(),channelId,number(g,"id"));
            for(var v:variants) { v.put("values",decode(string(v,"specValues"))); v.remove("specValues"); }
            g.put("variants",variants);
        }
        return goods;
    }
    @Transactional(rollbackFor=Exception.class)
    public long save(Save r) {
        String salesText=normalizeSalesText(r.salesText());
        TicketCatalogService.validateMapUrl(r.mapUrl());
        TicketCatalogService.validateMapUrl(r.seatMapUrl());
        // Serialize catalog edits within a channel, including retries of a new group.
        db.one("SELECT id FROM ticket_channel WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),r.channelId());
        require(r.dimensions().stream().map(Dimension::name).distinct().count()==r.dimensions().size(),"规格项名称不能重复");
        require(!r.enabled() || (!r.variants().isEmpty() && r.variants().stream().anyMatch(Variant::enabled)),"请至少启用一个规格组合");
        int timeIndex=-1;
        for(int i=0;i<r.dimensions().size();i++) {
            var d=r.dimensions().get(i);
            require(new HashSet<>(d.values()).size()==d.values().size(),"规格值不能重复");
            if(d.name().equals("演出场次")) timeIndex=i;
        }
        require(timeIndex>=0,"请保留演出场次规格项");
        Set<String> keys=new HashSet<>();
        for(var v:r.variants()) {
            require(v.values().size()==r.dimensions().size(),"规格组合不完整");
            for(int i=0;i<v.values().size();i++) require(r.dimensions().get(i).values().contains(v.values().get(i)),"规格组合包含无效选项");
            require(keys.add(encode(v.values())),"规格组合重复");
            require(v.values().get(timeIndex).matches("([01][0-9]|2[0-3]):[0-5][0-9]"),"演出场次应为 HH:mm");
        }
        require(!r.enabled() || r.variants().stream().anyMatch(v->v.enabled()),"至少启用一个规格组合");
        long id;
        if(r.id()==null) id=db.insert("INSERT INTO ticket_goods(tenant_id,channel_id,name,cover_url,description,dimensions,enabled) VALUES(?,?,?,?,?,?,?)",db.tenant(),r.channelId(),r.name(),r.coverUrl(),r.description(),encode(r.dimensions()),r.enabled());
        else {
            id=r.id(); db.one("SELECT id FROM ticket_goods WHERE tenant_id=? AND channel_id=? AND id=? FOR UPDATE",db.tenant(),r.channelId(),id);
            db.update("UPDATE ticket_goods SET name=?,cover_url=?,description=?,dimensions=?,enabled=? WHERE tenant_id=? AND channel_id=? AND id=?",r.name(),r.coverUrl(),r.description(),encode(r.dimensions()),r.enabled(),db.tenant(),r.channelId(),id);
        }
        if(r.mapUrl()!=null) db.update("UPDATE ticket_goods SET map_url=? WHERE tenant_id=? AND channel_id=? AND id=?",r.mapUrl(),db.tenant(),r.channelId(),id);
        if(r.seatMapUrl()!=null) db.update("UPDATE ticket_goods SET seat_map_url=? WHERE tenant_id=? AND channel_id=? AND id=?",r.seatMapUrl(),db.tenant(),r.channelId(),id);
        if(salesText!=null) db.update("UPDATE ticket_goods SET sales_text=? WHERE tenant_id=? AND channel_id=? AND id=?",salesText,db.tenant(),r.channelId(),id);
        var old=db.list("SELECT id,product_id,spec_values FROM ticket_goods_variant WHERE tenant_id=? AND channel_id=? AND goods_id=?",db.tenant(),r.channelId(),id);
        Set<Long> active=new HashSet<>();
        for(var v:r.variants()) {
            String key=encode(v.values());
            var match=old.stream().filter(o->string(o,"specValues").equals(key)).findFirst();
            Long productId=match.isPresent()?number(match.get(),"productId"):null;
            String label=String.join(" / ",v.values());
            String area="";
            for(int i=0;i<r.dimensions().size();i++) if(r.dimensions().get(i).name().equals("区域位置")) area=v.values().get(i);
            // Product name is an immutable snapshot on existing orders; new orders include full variant labels.
            String name=r.name()+" · "+label;
            require(name.length()<=80 && label.length()<=80,"商品名称与规格组合合计不能超过80字");
            var p=new TicketRequests.Product(productId,r.channelId(),name,r.coverUrl(),r.description(),label,v.price(),v.stock(),false,true,area,Objects.toString(v.unit(),"张"),v.adultCount(),v.discountCount(),Objects.toString(v.eligibility(),""),"");
            productId=catalog.saveProduct(p);
            if(match.isEmpty()) db.insert("INSERT INTO ticket_goods_variant(tenant_id,channel_id,goods_id,product_id,spec_values) VALUES(?,?,?,?,?)",db.tenant(),r.channelId(),id,productId,key);
            db.update("UPDATE ticket_goods_variant SET active=true,variant_enabled=? WHERE tenant_id=? AND channel_id=? AND goods_id=? AND product_id=?",v.enabled(),db.tenant(),r.channelId(),id,productId);
            active.add(productId);
            if(r.applySchedule()) schedules.saveBatch(new TicketRequests.ScheduleBatch(r.channelId(),productId,r.startDate(),r.endDate(),List.of(v.values().get(timeIndex)),List.of(1,2,3,4,5,6,7),v.price(),v.stock(),r.cutoffMinutes(),v.enabled(),r.overwrite()));
            if(r.enabled() && v.enabled()) {
                require(!db.list("SELECT id FROM ticket_schedule WHERE tenant_id=? AND channel_id=? AND product_id=? AND enabled=true AND sale_end_at>? AND stock>held+sold LIMIT 1",db.tenant(),r.channelId(),productId,java.sql.Timestamp.valueOf(TicketScheduleService.now())).isEmpty(),"规格 "+label+" 没有未来可售排期，请设置日期和库存");
                db.update("UPDATE ticket_product SET enabled=true WHERE tenant_id=? AND channel_id=? AND id=?",db.tenant(),r.channelId(),productId);
            }
        }
        // Removed variants are retained for historical orders and can later be re-enabled.
        for(var o:old) if(!active.contains(number(o,"productId"))) {
            db.update("UPDATE ticket_product SET enabled=false WHERE tenant_id=? AND channel_id=? AND id=?",db.tenant(),r.channelId(),number(o,"productId"));
            db.update("UPDATE ticket_goods_variant SET active=false WHERE tenant_id=? AND channel_id=? AND id=?",db.tenant(),r.channelId(),number(o,"id"));
        }
        return id;
    }
}
