package cn.iocoder.yudao.module.ticket.controller.app;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.ticket.service.TicketRefundService;
import org.springframework.web.bind.annotation.*;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
@RestController
@RequestMapping("/ticket/refund")
@ApiAccessLog(requestEnable=false,responseEnable=false)
public class AppTicketRefundController {
    private final TicketRefundService refunds;
    public AppTicketRefundController(TicketRefundService refunds){this.refunds=refunds;}
    @GetMapping("/get") public CommonResult<?> get(@RequestParam String appid,@RequestParam String orderId){return success(refunds.detail(appid,getLoginUserId(),orderId));}
    public record Apply(String appid,String orderId,String reason){}
    @PostMapping("/apply") public CommonResult<?> apply(@RequestBody Apply r){
        cn.iocoder.yudao.module.ticket.service.TicketStore.require(false,"请联系客服并提供订单号，由客服处理退款");
        return success(false);
    }
}
