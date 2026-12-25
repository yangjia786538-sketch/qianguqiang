package cn.iocoder.yudao.module.ticket.service;

import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.require;

@Service
public class TicketOrderReportService {
    private final TicketStore db;
    public TicketOrderReportService(TicketStore db) { this.db=db; }

    public Map<String,Object> query(Long channelId,String start,String end,String orderNo,String state,int page,boolean export) {
        return query(channelId,start,end,orderNo,null,state,page,export);
    }

    public Map<String,Object> query(Long channelId,String start,String end,String orderNo,String productName,String state,int page,boolean export) {
        require(page>=1 && page<=10000,"页码不正确");
        List<Object> args=new ArrayList<>(List.of(db.tenant()));
        String where=" WHERE tenant_id=?";
        if(channelId!=null) { where+=" AND channel_id=?";args.add(channelId); }
        LocalDate from=parse(start),to=parse(end);
        require(from==null || to==null || !from.isAfter(to),"结束日期不能早于开始日期");
        if(from!=null) {where+=" AND created_at>=?";args.add(from.atStartOfDay());}
        if(to!=null) {where+=" AND created_at<?";args.add(to.plusDays(1).atStartOfDay());}
        where+=TicketOrderService.orderFilters(orderNo,productName,args);
        where+=switch(Objects.toString(state,"ALL")) {
            case "ALL" -> "";
            case "PAID" -> " AND status='PAID' AND refund_status<>'SUCCESS'";
            case "REFUNDED" -> " AND refund_status='SUCCESS'";
            default -> throw cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0(400,"订单状态不正确");
        };
        long total=TicketStore.number(db.one("SELECT COUNT(*) AS total FROM ticket_order"+where,args.toArray()),"total");
        require(!export || total<=50000,"单次最多导出50000条，请缩小日期范围");
        List<Object> queryArgs=new ArrayList<>(args);
        queryArgs.add(export?50000:20);queryArgs.add(export?0:(page-1)*20);
        var rows=db.list("SELECT "+TicketOrderService.PUBLIC_COLUMNS+" FROM ticket_order"+where+" ORDER BY created_at DESC,id DESC LIMIT ? OFFSET ?",queryArgs.toArray());
        return Map.of("list",rows,"total",total);
    }
    private LocalDate parse(String value) {
        if(value==null || value.isBlank()) return null;
        try { return LocalDate.parse(value); }
        catch(java.time.format.DateTimeParseException e) {throw cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0(400,"日期格式应为yyyy-MM-dd");}
    }
}
