package cn.iocoder.yudao.module.ticket.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.*;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

/** All scenic performance dates and sale deadlines use Beijing time, independently of the host timezone. */
@Service
public class TicketScheduleService {
    public static final int CALENDAR_BATCH_SIZE = 40;
    private final TicketStore db;
    public TicketScheduleService(TicketStore db) { this.db=db; }
    public static LocalDateTime now() { return LocalDateTime.now(ZoneId.of("Asia/Shanghai")); }
    private YearMonth month(String value) {
        try {
            require(value!=null && value.matches("[0-9]{4}-[0-9]{2}"),"月份格式应为 YYYY-MM");
            return YearMonth.parse(value);
        } catch(DateTimeParseException e) { throw cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0(400,"月份不正确"); }
    }
    public List<Map<String,Object>> adminList(long channelId,long productId,String value) {
        db.one("SELECT id FROM ticket_product WHERE tenant_id=? AND channel_id=? AND id=?",db.tenant(),channelId,productId);
        return rows(channelId,List.of(productId),month(value),null);
    }
    public Map<String,Object> calendar(String appid,long productId,String value) {
        return calendars(appid,List.of(productId),value);
    }
    public Map<String,Object> calendars(String appid,List<Long> products,String value) {
        require(products!=null && !products.isEmpty() && products.size()<=CALENDAR_BATCH_SIZE
                && products.stream().allMatch(id -> id!=null && id>0)
                && new HashSet<>(products).size()==products.size(),"请选择有效且不重复的票档");
        var channel=db.channel(appid); long channelId=number(channel,"id");
        LocalDateTime asOf=now();
        YearMonth selected=month(value); YearMonth current=YearMonth.from(asOf);
        require(!selected.isBefore(current) && !selected.isAfter(current.plusMonths(12)),"仅可查询当前至未来十二个月的排期");
        List<Object> args=new ArrayList<>(List.of(db.tenant(),channelId));
        args.addAll(products);
        String ids=String.join(",",Collections.nCopies(products.size(),"?"));
        var available=db.list("SELECT id FROM ticket_product WHERE tenant_id=? AND channel_id=? AND id IN ("+ids+") AND enabled=true AND scheduled=true",args.toArray());
        require(available.size()==products.size(),"记录不存在或不可访问");
        return Map.of("today",asOf.toLocalDate().toString(),"serverTime",asOf.toString(),"rows",rows(channelId,products,selected,asOf));
    }
    private List<Map<String,Object>> rows(long channel,List<Long> products,YearMonth month,LocalDateTime asOf) {
        boolean publicOnly=asOf!=null;
        String ids=String.join(",",Collections.nCopies(products.size(),"?"));
        String sql="SELECT id,product_id,performance_date,session_time,price,stock,held,sold,stock-held-sold AS available,sale_end_at,enabled FROM ticket_schedule WHERE tenant_id=? AND channel_id=? AND product_id IN ("+ids+") AND performance_date>=? AND performance_date<?";
        List<Object> args=new ArrayList<>(List.of(db.tenant(),channel));
        args.addAll(products);
        args.add(java.sql.Date.valueOf(month.atDay(1)));
        args.add(java.sql.Date.valueOf(month.plusMonths(1).atDay(1)));
        if(publicOnly) { sql+=" AND enabled=true AND sale_end_at>?"; args.add(Timestamp.valueOf(asOf)); }
        var rows=db.list(sql+" ORDER BY product_id,performance_date,session_time",args.toArray());
        for(var row:rows) {
            row.put("performanceDate",row.get("performanceDate").toString());
            row.put("saleEndAt",((Timestamp)row.get("saleEndAt")).toLocalDateTime().toString());
            if(publicOnly) { row.remove("held"); row.remove("sold"); row.remove("stock"); }
        }
        return rows;
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Integer> saveBatch(TicketRequests.ScheduleBatch r) {
        LocalDate start,end;
        try { start=LocalDate.parse(r.startDate()); end=LocalDate.parse(r.endDate()); }
        catch(Exception e) { throw cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0(400,"日期格式不正确"); }
        require(!end.isBefore(start) && ChronoUnit.DAYS.between(start,end)<=92,"每次最多配置连续93天");
        require(!start.isBefore(now().toLocalDate()) && !end.isAfter(now().toLocalDate().plusYears(1)),"排期必须在今天至未来一年内");
        require(r.times()!=null && !r.times().isEmpty() && r.times().size()<=8 && new HashSet<>(r.times()).size()==r.times().size(),"请填写1至8个不重复的场次");
        require(r.times().stream().allMatch(time -> time!=null&&time.matches("([01][0-9]|2[0-3]):[0-5][0-9]")),"场次时间应为 HH:mm");
        require(r.weekdays()!=null && !r.weekdays().isEmpty() && r.weekdays().stream().allMatch(d->d>=1&&d<=7),"请选择有效星期");
        require(r.price()>0 && r.price()<=100000000 && r.stock()>=0 && r.stock()<=10000000 && r.cutoffMinutes()>=0 && r.cutoffMinutes()<=43200,"价格、库存或停售时间不正确");
        var product=db.one("SELECT * FROM ticket_product WHERE tenant_id=? AND channel_id=? AND id=? FOR UPDATE",db.tenant(),r.channelId(),r.productId());
        require(Boolean.TRUE.equals(product.get("scheduled")),"请先将票档切换为日期排期销售");
        var grouped=db.list("SELECT v.spec_values,g.dimensions FROM ticket_goods_variant v JOIN ticket_goods g ON g.id=v.goods_id AND g.tenant_id=v.tenant_id AND g.channel_id=v.channel_id WHERE v.tenant_id=? AND v.channel_id=? AND v.product_id=?",db.tenant(),r.channelId(),r.productId());
        if(!grouped.isEmpty()) {
            try {
                var mapper=new com.fasterxml.jackson.databind.ObjectMapper();
                var dimensions=mapper.readTree(string(grouped.get(0),"dimensions"));
                var values=mapper.readTree(string(grouped.get(0),"specValues"));
                String fixed=null;
                for(int i=0;i<dimensions.size();i++) if(dimensions.get(i).get("name").asText().equals("演出场次")) fixed=values.get(i).asText();
                require(fixed!=null && r.times().size()==1 && r.times().get(0).equals(fixed),"排期场次必须与商品规格一致");
            } catch(com.fasterxml.jackson.core.JsonProcessingException e) { throw new IllegalStateException("商品规格读取失败",e); }
        }

        int created=0,updated=0,skipped=0;
        for(LocalDate date=start;!date.isAfter(end);date=date.plusDays(1)) {
            if(!r.weekdays().contains(date.getDayOfWeek().getValue())) continue;
            for(String time:r.times()) {
                require(time!=null&&time.matches("([01][0-9]|2[0-3]):[0-5][0-9]"),"场次时间应为 HH:mm");
                LocalDateTime cutoff=date.atTime(LocalTime.parse(time)).minusMinutes(r.cutoffMinutes());
                if(Boolean.TRUE.equals(r.enabled()) && !cutoff.isAfter(now())) { skipped++; continue; }
                var existing=db.list("SELECT * FROM ticket_schedule WHERE tenant_id=? AND channel_id=? AND product_id=? AND performance_date=? AND session_time=? FOR UPDATE",db.tenant(),r.channelId(),r.productId(),java.sql.Date.valueOf(date),time);
                if(!existing.isEmpty()) {
                    if(!Boolean.TRUE.equals(r.overwrite())) { skipped++; continue; }
                    var old=existing.get(0);
                    require(r.stock()>=number(old,"held")+number(old,"sold"),date+" "+time+" 库存不能少于已占用和已售数量");
                    db.update("UPDATE ticket_schedule SET price=?,stock=?,sale_end_at=?,enabled=? WHERE tenant_id=? AND id=?",r.price(),r.stock(),Timestamp.valueOf(cutoff),r.enabled(),db.tenant(),number(old,"id")); updated++;
                } else {
                    db.insert("INSERT INTO ticket_schedule(tenant_id,channel_id,product_id,performance_date,session_time,price,stock,sale_end_at,enabled) VALUES(?,?,?,?,?,?,?,?,?)",db.tenant(),r.channelId(),r.productId(),java.sql.Date.valueOf(date),time,r.price(),r.stock(),Timestamp.valueOf(cutoff),r.enabled()); created++;
                }
            }
        }
        require(created+updated+skipped>0,"所选日期范围内没有匹配的星期");
        return Map.of("created",created,"updated",updated,"skipped",skipped);
    }
}
