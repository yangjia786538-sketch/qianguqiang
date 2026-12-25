package cn.iocoder.yudao.module.ticket.controller.admin;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.ticket.service.TicketGuestService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
@RestController
@RequestMapping("/ticket/order")
@ApiAccessLog(requestEnable=false,responseEnable=false,sanitizeKeys={"name","mobile","idCard"})
public class AdminTicketGuestController {
 private final TicketGuestService guests;
 public AdminTicketGuestController(TicketGuestService guests){this.guests=guests;}
 public record Reveal(String id,String purpose){}
 @PostMapping("/visitor") @PreAuthorize("@ss.hasPermission('ticket:order:visitor')")
 public CommonResult<?> visitor(@RequestBody Reveal r){return success(guests.reveal(r.id(),getLoginUserId(),r.purpose()));}
 public record VisitorPage(java.util.List<String> ids,String purpose){}
 @PostMapping("/visitors") @PreAuthorize("@ss.hasPermission('ticket:order:visitor')")
 public CommonResult<?> visitors(@RequestBody VisitorPage page){
     return success(guests.revealPage(page.ids(),getLoginUserId(),page.purpose()));
 }
}
