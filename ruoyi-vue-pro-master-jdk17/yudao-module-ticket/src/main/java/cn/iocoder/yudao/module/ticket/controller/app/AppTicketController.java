package cn.iocoder.yudao.module.ticket.controller.app;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.ticket.service.*;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;
import static cn.iocoder.yudao.framework.common.util.servlet.ServletUtils.getClientIP;

@RestController
@ApiAccessLog(requestEnable=false,responseEnable=false,sanitizeKeys={"guest","name","mobile","idCard"})
@RequestMapping("/ticket")
public class AppTicketController {
    private final TicketCatalogService catalog;
    private final TicketLoginService login;
    private final TicketOrderService orders;
    private final TicketAgreementService agreements;
    public AppTicketController(TicketCatalogService catalog,TicketLoginService login,TicketOrderService orders, TicketAgreementService agreements) {
        this.catalog=catalog; this.login=login; this.orders=orders; this.agreements=agreements;
    }
    @GetMapping("/agreement") @PermitAll
    public CommonResult<?> agreement(@RequestParam("appid") String appid) { return success(agreements.current(appid)); }
    @GetMapping("/payment-mode") @PermitAll
    public CommonResult<?> paymentMode() { return success(catalog.paymentMode()); }
    @GetMapping("/catalog") @PermitAll
    public CommonResult<?> catalog(@RequestParam String appid) { return success(catalog.catalog(appid)); }
    @org.springframework.beans.factory.annotation.Autowired private TicketScheduleService schedules;
    @GetMapping("/calendar") @PermitAll
    public CommonResult<?> calendar(@RequestParam String appid,@RequestParam long productId,@RequestParam String month) {
        return success(schedules.calendar(appid,productId,month));
    }
    @GetMapping("/calendars") @PermitAll
    public CommonResult<?> calendars(@RequestParam("appid") String appid,
            @RequestParam("productIds") List<Long> productIds,@RequestParam("month") String month) {
        return success(schedules.calendars(appid,productIds,month));
    }
    @PostMapping("/login") @PermitAll
    public CommonResult<?> login(@Valid @RequestBody TicketRequests.Login req) {
        agreements.validateConsent(req.appid(),req.agreementVersion(),req.accepted());
        return success(login.login(req,getClientIP()));
    }
    @org.springframework.beans.factory.annotation.Autowired private TicketProfileService profiles;
    @GetMapping("/profile")
    public CommonResult<?> profile(@RequestParam String appid) { return success(profiles.profile(appid,getLoginUserId())); }
    @PostMapping("/phone/bind")
    public CommonResult<?> bindPhone(@Valid @RequestBody TicketRequests.PhoneBind req) {
        return success(profiles.bind(req.appid(),getLoginUserId(),req.code(),req.agreementVersion(),req.accepted()));
    }
    @ExceptionHandler({org.springframework.web.bind.MethodArgumentNotValidException.class,org.springframework.http.converter.HttpMessageNotReadableException.class})
    public CommonResult<?> invalidInput(Exception ignored) { return CommonResult.error(400,"提交信息格式不正确，请核对必填项后重试"); }
    @PostMapping("/order/create")
    public CommonResult<?> create(@Valid @RequestBody TicketRequests.CreateOrder req) { return success(orders.createWithGuest(getLoginUserId(),req,getClientIP())); }
    @PostMapping("/order/pay")
    public CommonResult<?> pay(@RequestParam String appid,@RequestParam String id) { return success(orders.submit(appid,getLoginUserId(),id,getClientIP())); }
    @GetMapping("/order/get")
    public CommonResult<?> get(@RequestParam String appid,@RequestParam String id,@RequestParam(defaultValue="false") boolean sync) {
        orders.get(appid,getLoginUserId(),id); // Ownership before any synchronization side effect.
        if(sync) orders.sync(id,null);
        return success(orders.get(appid,getLoginUserId(),id));
    }
    @GetMapping("/order/list")
    public CommonResult<?> list(@RequestParam String appid,@RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="ALL") String state,@RequestParam(defaultValue="") String query) {
        return success(orders.mine(appid,getLoginUserId(),page,state,query));
    }
    @GetMapping("/order/summary")
    public CommonResult<?> summary(@RequestParam String appid) { return success(orders.summary(appid,getLoginUserId())); }
}
