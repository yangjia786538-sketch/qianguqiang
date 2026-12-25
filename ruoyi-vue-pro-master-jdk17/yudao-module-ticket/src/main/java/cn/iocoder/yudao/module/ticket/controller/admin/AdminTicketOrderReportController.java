package cn.iocoder.yudao.module.ticket.controller.admin;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.excel.core.util.ExcelUtils;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.ticket.service.TicketOrderReportService;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import java.math.BigDecimal;

@RestController
@RequestMapping("/ticket/order-report")
@ApiAccessLog(requestEnable=false,responseEnable=false)
@PreAuthorize("@ss.hasPermission('ticket:order:query')")
public class AdminTicketOrderReportController {
    private final TicketOrderReportService reports;
    public AdminTicketOrderReportController(TicketOrderReportService reports) {this.reports=reports;}
    @GetMapping("/list")
    public CommonResult<?> list(@RequestParam(required=false) Long channelId,@RequestParam(required=false) String start,
            @RequestParam(required=false) String end,@RequestParam(required=false) String orderNo,
            @RequestParam(required=false) String productName,@RequestParam(defaultValue="ALL") String state,
            @RequestParam(defaultValue="1") int page) {
        return CommonResult.success(reports.query(channelId,start,end,orderNo,productName,state,page,false));
    }
    @GetMapping("/export")
    @SuppressWarnings("unchecked")
    public void export(HttpServletResponse response,@RequestParam(required=false) Long channelId,
            @RequestParam(required=false) String start,@RequestParam(required=false) String end,
            @RequestParam(required=false) String orderNo,@RequestParam(required=false) String productName,
            @RequestParam(defaultValue="ALL") String state) throws java.io.IOException {
        var result=reports.query(channelId,start,end,orderNo,productName,state,1,true);
        var rows=(List<Map<String,Object>>)result.get("list");
        List<List<Object>> data=new ArrayList<>();
        for(var row:rows) {
            List<Object> line=new ArrayList<>();
            for(String key:List.of("id","channelName","productName","sessionLabel","quantity")) line.add(Objects.toString(row.get(key),""));
            line.add(new BigDecimal(row.get("amount").toString()).movePointLeft(2));
            line.add(new BigDecimal(Objects.toString(row.get("refundAmount"),"0")).movePointLeft(2));
            line.add("SUCCESS".equals(row.get("refundStatus"))?"已退款":"PAID".equals(row.get("status"))?"已付款":"WAITING".equals(row.get("status"))?"待付款":"已关闭");
            line.add(Boolean.TRUE.equals(row.get("simulatedPayment"))?"模拟支付":"真实支付");
            line.add(Objects.toString(row.get("createdAt"),""));line.add(Objects.toString(row.get("paidAt"),""));
            data.add(line);
        }
        ExcelUtils.write(response,"订单.xlsx","订单",List.of("订单编号","小程序","门票","场次","张数","订单金额（元）","退款金额（元）","状态","支付类型","下单时间","付款时间").stream().map(List::of).toList(),data);
    }
}
