package cn.iocoder.yudao.module.ticket.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.*;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

/** Adds one performance without re-saving existing variants or their schedules. */
@Service
public class TicketSessionService {
    private final TicketStore db;
    private final TicketCatalogService catalog;
    private final TicketScheduleService schedules;
    private final ObjectMapper json;
    public TicketSessionService(TicketStore db, TicketCatalogService catalog, TicketScheduleService schedules, ObjectMapper json) {
        this.db=db; this.catalog=catalog; this.schedules=schedules; this.json=json;
    }
    public record Price(@Positive long templateProductId, @Min(1) @Max(100000000) int price,
                        @Min(1) @Max(10000000) int stock) {}
    public record Basic(@NotBlank @Size(max=60) String name,
                        @NotNull @Size(max=500) @Pattern(regexp=TicketRequests.IMAGE_URL) String coverUrl,
                        @NotBlank @Size(max=2000) String description,
                        @Size(max=500) @Pattern(regexp=TicketRequests.IMAGE_URL) String mapUrl,
                        @Size(max=500) @Pattern(regexp=TicketRequests.IMAGE_URL) String seatMapUrl,
                        @Size(max=12) String salesText) {
        public Basic(String name,String coverUrl,String description) { this(name,coverUrl,description,null,null,null); }
        public Basic(String name,String coverUrl,String description,String mapUrl,String seatMapUrl) { this(name,coverUrl,description,mapUrl,seatMapUrl,null); }
    }
    public record Add(@Positive long channelId, @Positive long goodsId, @NotBlank String date,
                      @Pattern(regexp="([01][0-9]|2[0-3]):[0-5][0-9]") @NotNull String time,
                      @Min(0) @Max(43200) int cutoffMinutes,
                      @NotEmpty @Size(max=200) List<@Valid Price> prices, @Valid Basic basic) {
        public Add(long channelId,long goodsId,String date,String time,int cutoffMinutes,List<Price> prices) { this(channelId,goodsId,date,time,cutoffMinutes,prices,null); }
    }
    private LocalDate date(String value) {
        LocalDate d;
        try { d=LocalDate.parse(value); } catch(Exception e) { throw new IllegalArgumentException("请选择有效日期"); }
        require(!d.isBefore(TicketScheduleService.now().toLocalDate()) && !d.isAfter(TicketScheduleService.now().toLocalDate().plusYears(1)),"日期必须在今天至未来一年内");
        return d;
    }
    private String encode(Object value) {
        try { return json.writeValueAsString(value); } catch(Exception e) { throw new IllegalStateException("规格读取失败",e); }
    }
    private List<TicketGoodsService.Dimension> dimensions(Map<String,Object> g) {
        try { return json.readValue(string(g,"dimensions"),new TypeReference<List<TicketGoodsService.Dimension>>(){}); }
        catch(Exception e) { throw new IllegalStateException("规格读取失败",e); }
    }
    private List<String> values(Map<String,Object> row) {
        try { return json.readValue(string(row,"specValues"),new TypeReference<List<String>>(){}); }
        catch(Exception e) { throw new IllegalStateException("规格读取失败",e); }
    }
    private int timeIndex(List<TicketGoodsService.Dimension> dims) {
        for(int i=0;i<dims.size();i++) if(dims.get(i).name().equals("演出场次")) return i;
        throw new IllegalArgumentException("商品缺少演出场次规格");
    }
    private List<Map<String,Object>> templates(long channel,long goods,int ti) {
        var rows=db.list("SELECT p.*,v.spec_values FROM ticket_goods_variant v JOIN ticket_product p ON p.id=v.product_id AND p.tenant_id=v.tenant_id AND p.channel_id=v.channel_id WHERE v.tenant_id=? AND v.channel_id=? AND v.goods_id=? AND v.active=true AND v.variant_enabled=true ORDER BY v.id",db.tenant(),channel,goods);
        var groups=new LinkedHashMap<String,Map<String,Object>>();
        for(var row:rows) { var v=new ArrayList<>(values(row)); v.remove(ti); groups.putIfAbsent(encode(v),row); }
        require(!groups.isEmpty(),"请先设置至少一个启用的票档");
        return new ArrayList<>(groups.values());
    }
    public List<Map<String,Object>> prices(long channel,long goods,String value) {
        LocalDate day=date(value);
        var g=db.one("SELECT * FROM ticket_goods WHERE tenant_id=? AND channel_id=? AND id=?",db.tenant(),channel,goods);
        int ti=timeIndex(dimensions(g));
        var all=db.list("SELECT s.price,s.session_time,v.spec_values FROM ticket_schedule s JOIN ticket_goods_variant v ON v.product_id=s.product_id AND v.tenant_id=s.tenant_id AND v.channel_id=s.channel_id WHERE s.tenant_id=? AND s.channel_id=? AND v.goods_id=? AND s.performance_date=? AND s.enabled=true AND v.active=true AND v.variant_enabled=true ORDER BY s.session_time",db.tenant(),channel,goods,java.sql.Date.valueOf(day));
        var result=new ArrayList<Map<String,Object>>();
        for(var template:templates(channel,goods,ti)) {
            var spec=new ArrayList<>(values(template)); spec.remove(ti);
            var options=new ArrayList<Map<String,Object>>();
            for(var slot:all) {
                var candidate=new ArrayList<>(values(slot)); candidate.remove(ti);
                if(spec.equals(candidate)) options.add(Map.of("time",string(slot,"sessionTime"),"price",number(slot,"price")));
            }
            var distinct=options.stream().map(o->number(o,"price")).distinct().toList();
            var row=new LinkedHashMap<String,Object>();
            row.put("templateProductId",number(template,"id")); row.put("label",String.join(" · ",spec));
            row.put("price",distinct.size()>1?null:distinct.isEmpty()?number(template,"price"):distinct.get(0));
            row.put("source",options.isEmpty()?"preset":distinct.size()>1?"mixed":"day"); row.put("options",options);
            result.add(row);
        }
        return result;
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Integer> add(Add r) {
        LocalDate day=date(r.date());
        require(r.time()!=null && r.time().matches("([01][0-9]|2[0-3]):[0-5][0-9]"),"请选择有效场次时间");
        require(r.cutoffMinutes()>=0 && r.cutoffMinutes()<=43200 && day.atTime(LocalTime.parse(r.time())).minusMinutes(r.cutoffMinutes()).isAfter(TicketScheduleService.now()),"新增场次必须尚未到停售时间");
        var g=db.one("SELECT * FROM ticket_goods WHERE tenant_id=? AND channel_id=? AND id=? FOR UPDATE",db.tenant(),r.channelId(),r.goodsId());
        var dims=dimensions(g); int ti=timeIndex(dims);
        var templates=templates(r.channelId(),r.goodsId(),ti);
        require(r.prices()!=null && r.prices().size()==templates.size(),"票档发生变化，请重新打开新增场次");
        var requested=new HashMap<Long,Price>();
        for(var p:r.prices()) { require(p!=null && p.price()>0 && p.price()<=100000000 && p.stock()>0 && p.stock()<=10000000,"请填写有效价格和独立库存"); require(requested.put(p.templateProductId(),p)==null,"票档不能重复"); }
        require(templates.stream().allMatch(t->requested.containsKey(number(t,"id"))),"票档不属于当前商品，请刷新后重试");
        if(r.basic()!=null) {
            var b=r.basic();
            String salesText=TicketGoodsService.normalizeSalesText(b.salesText());
            TicketCatalogService.validateMapUrl(b.mapUrl()); TicketCatalogService.validateMapUrl(b.seatMapUrl());
            require(b.name()!=null && !b.name().isBlank() && b.name().trim().length()<=60 && b.description()!=null && !b.description().isBlank() && b.description().length()<=2000 && b.coverUrl()!=null && b.coverUrl().length()<=500 && b.coverUrl().matches(TicketRequests.IMAGE_URL),"请填写有效的门票名称、封面和购票说明");
            var variants=db.list("SELECT product_id,spec_values FROM ticket_goods_variant WHERE tenant_id=? AND channel_id=? AND goods_id=? AND active=true",db.tenant(),r.channelId(),r.goodsId());
            for(var v:variants) require((b.name().trim()+" · "+String.join(" / ",values(v))).length()<=80,"商品名称与规格组合合计不能超过80字");
            db.update("UPDATE ticket_goods SET name=?,cover_url=?,description=? WHERE tenant_id=? AND channel_id=? AND id=?",b.name().trim(),b.coverUrl(),b.description().trim(),db.tenant(),r.channelId(),r.goodsId());
            for(var v:variants) db.update("UPDATE ticket_product SET name=?,cover_url=?,description=? WHERE tenant_id=? AND channel_id=? AND id=?",b.name().trim()+" · "+String.join(" / ",values(v)),b.coverUrl(),b.description().trim(),db.tenant(),r.channelId(),number(v,"productId"));
            if(b.mapUrl()!=null) db.update("UPDATE ticket_goods SET map_url=? WHERE tenant_id=? AND channel_id=? AND id=?",b.mapUrl(),db.tenant(),r.channelId(),r.goodsId());
            if(b.seatMapUrl()!=null) db.update("UPDATE ticket_goods SET seat_map_url=? WHERE tenant_id=? AND channel_id=? AND id=?",b.seatMapUrl(),db.tenant(),r.channelId(),r.goodsId());
            if(salesText!=null) db.update("UPDATE ticket_goods SET sales_text=? WHERE tenant_id=? AND channel_id=? AND id=?",salesText,db.tenant(),r.channelId(),r.goodsId());
            g.put("name",b.name().trim()); g.put("coverUrl",b.coverUrl()); g.put("description",b.description().trim());
        }
        var times=new ArrayList<>(dims.get(ti).values()); if(!times.contains(r.time())) times.add(r.time());
        require(times.size()<=20,"每个商品最多20个场次");
        long combinations=times.size(); for(int i=0;i<dims.size();i++) if(i!=ti) combinations*=dims.get(i).values().size();
        require(combinations<=200,"最多支持200个规格组合");
        dims.set(ti,new TicketGoodsService.Dimension("演出场次",times));
        db.update("UPDATE ticket_goods SET dimensions=? WHERE tenant_id=? AND channel_id=? AND id=?",encode(dims),db.tenant(),r.channelId(),r.goodsId());
        int created=0;
        for(var template:templates) {
            Price p=requested.get(number(template,"id")); var spec=new ArrayList<>(values(template)); spec.set(ti,r.time());
            String key=encode(spec),label=String.join(" / ",spec),name=string(g,"name")+" · "+label;
            require(name.length()<=80 && label.length()<=80,"商品名称与规格组合合计不能超过80字");
            var old=db.list("SELECT product_id FROM ticket_goods_variant WHERE tenant_id=? AND channel_id=? AND goods_id=? AND spec_values=?",db.tenant(),r.channelId(),r.goodsId(),key);
            long product;
            if(old.isEmpty()) {
                product=catalog.saveProduct(new TicketRequests.Product(null,r.channelId(),name,string(g,"coverUrl"),string(g,"description"),label,p.price(),p.stock(),false,true,string(template,"areaName"),string(template,"unit"),(int)number(template,"adultCount"),(int)number(template,"discountCount"),string(template,"eligibility"),string(template,"experience")));
                db.insert("INSERT INTO ticket_goods_variant(tenant_id,channel_id,goods_id,product_id,spec_values) VALUES(?,?,?,?,?)",db.tenant(),r.channelId(),r.goodsId(),product,key);
            } else product=number(old.get(0),"productId");
            require(db.list("SELECT id FROM ticket_schedule WHERE tenant_id=? AND channel_id=? AND product_id=? AND performance_date=? AND session_time=?",db.tenant(),r.channelId(),product,java.sql.Date.valueOf(day),r.time()).isEmpty(),"该日期的场次已存在，请在价格日历修改");
            var result=schedules.saveBatch(new TicketRequests.ScheduleBatch(r.channelId(),product,r.date(),r.date(),List.of(r.time()),List.of(1,2,3,4,5,6,7),p.price(),p.stock(),r.cutoffMinutes(),true,false));
            require(result.get("created")==1,"场次状态已变化，请刷新后重试");
            db.update("UPDATE ticket_goods_variant SET active=true,variant_enabled=true WHERE tenant_id=? AND channel_id=? AND goods_id=? AND product_id=?",db.tenant(),r.channelId(),r.goodsId(),product);
            db.update("UPDATE ticket_product SET enabled=? WHERE tenant_id=? AND channel_id=? AND id=?",g.get("enabled"),db.tenant(),r.channelId(),product);
            created++;
        }
        return Map.of("created",created);
    }
}
