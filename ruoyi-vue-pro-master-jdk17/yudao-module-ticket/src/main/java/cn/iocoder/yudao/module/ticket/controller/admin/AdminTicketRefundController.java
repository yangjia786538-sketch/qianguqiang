package cn.iocoder.yudao.module.ticket.controller.admin;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.ticket.service.*;
import cn.iocoder.yudao.module.pay.api.notify.dto.PayRefundNotifyReqDTO;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;
@RestController
@RequestMapping("/ticket")
@ApiAccessLog(requestEnable=false,responseEnable=false)
public class AdminTicketRefundController {
    private final TicketRefundService refunds;
    public AdminTicketRefundController(TicketRefundService refunds){this.refunds=refunds;}
    @GetMapping("/refund/rules") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> rules(@RequestParam long channelId){return success(refunds.rules(channelId));}
    @GetMapping("/refund/products") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> products(@RequestParam long channelId){return success(refunds.products(channelId));}
    @PostMapping("/refund/rule/save") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> save(@RequestBody TicketRefundService.Rule r){refunds.saveRule(r);return success(true);}
    @GetMapping("/refund/list") @PreAuthorize("@ss.hasPermission('ticket:refund:query')")
    public CommonResult<?> list(@RequestParam(required=false) Long channelId,@RequestParam(required=false) String status,@RequestParam(defaultValue="1") int page,@RequestParam(required=false) String orderId){return success(refunds.list(channelId,status,page,orderId));}
    @GetMapping("/refund/order") @PreAuthorize("@ss.hasPermission('ticket:refund:query')")
    public CommonResult<?> order(@RequestParam String orderId,@RequestParam(required=false) Long channelId){return success(refunds.lookup(orderId,channelId));}
    public record Manual(String orderId,long channelId,long amount,String reason){}
    @PostMapping("/refund/manual") @PreAuthorize("@ss.hasPermission('ticket:refund:review')")
    public CommonResult<?> manual(@RequestBody Manual r){return success(refunds.manual(r.orderId(),r.channelId(),r.amount(),r.reason(),getLoginUserId(),getClientIP()));}
    @GetMapping("/refund/logs") @PreAuthorize("@ss.hasPermission('ticket:refund:query')")
    public CommonResult<?> logs(@RequestParam String id){return success(refunds.logs(id));}
    public record Review(String id,boolean approve,String note){}
    @PostMapping("/refund/review") @PreAuthorize("@ss.hasPermission('ticket:refund:review')")
    public CommonResult<?> review(@RequestBody Review r){refunds.review(r.id(),r.approve(),r.note(),getLoginUserId(),getClientIP());return success(true);}
    @PostMapping("/refund/retry") @PreAuthorize("@ss.hasPermission('ticket:refund:review')")
    public CommonResult<?> retry(@RequestParam String id){refunds.retry(id,getLoginUserId(),getClientIP());return success(true);}
    @PostMapping("/notify-refund") @PermitAll
    public CommonResult<?> notifyRefund(@Valid @RequestBody PayRefundNotifyReqDTO r){refunds.sync(r.getMerchantRefundId(),r.getPayRefundId());return success(true);}
}
