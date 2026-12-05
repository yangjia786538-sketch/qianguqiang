package cn.iocoder.yudao.module.ticket.controller.admin;

import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.module.ticket.service.TicketPaymentSettingsService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;

@RestController
@RequestMapping("/ticket/payment")
public class AdminTicketPaymentController {
    private final TicketPaymentSettingsService settings;
    public AdminTicketPaymentController(TicketPaymentSettingsService settings){this.settings=settings;}
    @GetMapping("/settings") @PreAuthorize("@ss.hasPermission('ticket:payment:query')")
    public CommonResult<?> get(){return success(settings.settings());}
    @PostMapping("/merchant/save") @PreAuthorize("@ss.hasPermission('ticket:payment:update')")
    @ApiAccessLog(requestEnable=false,responseEnable=false,
            sanitizeKeys={"apiV3Key","merchantCertificate","privateKeyContent","publicKeyContent"},
            operateModule="微信支付配置",operateName="保存商户配置")
    public CommonResult<?> save(@Valid @RequestBody TicketPaymentSettingsService.MerchantUpdate request){return success(settings.save(request));}
    @PostMapping("/channel/connect") @PreAuthorize("@ss.hasPermission('ticket:payment:update')")
    public CommonResult<?> connect(@Valid @RequestBody TicketPaymentSettingsService.Connect request){return success(settings.connect(request));}
    @PostMapping("/check") @PreAuthorize("@ss.hasPermission('ticket:payment:query')")
    public CommonResult<?> check(){return success(settings.settings());}
}
