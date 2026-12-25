package cn.iocoder.yudao.module.ticket.controller.admin;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.ticket.service.TicketAgreementService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@RestController
@RequestMapping("/ticket/agreement")
@ApiAccessLog(requestEnable=false,responseEnable=false)
public class AdminTicketAgreementController {
    private final TicketAgreementService service;
    public AdminTicketAgreementController(TicketAgreementService service) { this.service=service; }

    @GetMapping("/get") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> get(@RequestParam("channelId") long id) {
        return success(service.get(id));
    }
    @GetMapping("/version") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> version(@RequestParam("channelId") long id,@RequestParam("version") long version) {
        return success(service.history(id,version));
    }
    @PostMapping("/save") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> save(@Valid @RequestBody TicketAgreementService.Save req) {
        return success(service.write(req,false,getLoginUserId()));
    }
    @PostMapping("/publish") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> publish(@Valid @RequestBody TicketAgreementService.Save req) {
        return success(service.write(req,true,getLoginUserId()));
    }
    @GetMapping("/consents") @PreAuthorize("@ss.hasPermission('ticket:config:query') and @ss.hasPermission('ticket:order:query')")
    public CommonResult<?> consents(@RequestParam("channelId") long id,@RequestParam(defaultValue="1",name="page") int page) {
        return success(service.consents(id,page));
    }
}
