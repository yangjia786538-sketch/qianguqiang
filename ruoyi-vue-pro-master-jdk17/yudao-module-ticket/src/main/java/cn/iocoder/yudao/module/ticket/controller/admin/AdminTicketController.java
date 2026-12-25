package cn.iocoder.yudao.module.ticket.controller.admin;

import cn.iocoder.yudao.framework.common.pojo.CommonResult;
import cn.iocoder.yudao.framework.security.core.service.SecurityFrameworkService;
import cn.iocoder.yudao.framework.apilog.core.annotation.ApiAccessLog;
import cn.iocoder.yudao.module.ticket.service.*;
import cn.iocoder.yudao.module.pay.api.notify.dto.PayOrderNotifyReqDTO;
import jakarta.annotation.security.PermitAll;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.format.annotation.DateTimeFormat;
import java.time.LocalDate;
import static cn.iocoder.yudao.framework.common.pojo.CommonResult.success;
import static cn.iocoder.yudao.framework.security.core.util.SecurityFrameworkUtils.getLoginUserId;

@RestController
@ApiAccessLog(requestEnable=false,responseEnable=false)
@RequestMapping("/ticket")
public class AdminTicketController {
    private final TicketCatalogService catalog;
    private final TicketOrderService orders;
    public AdminTicketController(TicketCatalogService catalog, TicketOrderService orders) { this.catalog=catalog; this.orders=orders; }
    @org.springframework.beans.factory.annotation.Autowired private TicketWechatCredentialService credentials;
    public record WechatSecret(Long channelId,String appSecret) {
        @Override public String toString() { return "WechatSecret[redacted]"; }
    }
    @GetMapping("/channel/wechat") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> wechatStatus(@RequestParam("channelId") long channelId) { return success(credentials.status(channelId)); }
    @PostMapping("/channel/wechat/save") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> saveWechat(@RequestBody WechatSecret req) {
        TicketStore.require(req.channelId()!=null,"请选择小程序"); credentials.save(req.channelId(),req.appSecret()); return success(true);
    }
    @GetMapping("/payment-mode") @PreAuthorize("@ss.hasAnyPermissions('ticket:config:query','ticket:order:query')")
    public CommonResult<?> paymentMode() { return success(catalog.paymentMode()); }
    @GetMapping("/channel/list") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> channels() { return success(catalog.channels()); }
    @PostMapping("/channel/save") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> saveChannel(@Valid @RequestBody TicketRequests.Channel req) { return success(catalog.saveChannel(req)); }
    @org.springframework.beans.factory.annotation.Autowired private TicketHomeService home;
    @GetMapping("/home/get") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> home(@RequestParam("channelId") long channelId){return success(home.get(channelId));}
    @PostMapping("/home/save") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> saveHome(@Valid @RequestBody TicketHomeService.Save req){return success(home.save(req));}
    @PostMapping("/home/publish") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> publishHome(@Valid @RequestBody TicketHomeService.Publish req){return success(home.publish(req));}
    @org.springframework.beans.factory.annotation.Autowired private TicketGoodsService goods;
    @org.springframework.beans.factory.annotation.Autowired private TicketSessionService sessions;
    @GetMapping("/goods/session-prices") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> sessionPrices(@RequestParam("channelId") long channelId,@RequestParam("goodsId") long goodsId,@RequestParam("date") String date) { return success(sessions.prices(channelId,goodsId,date)); }
    @PostMapping("/goods/session-add") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> addSession(@Valid @RequestBody TicketSessionService.Add req) { return success(sessions.add(req)); }
    @GetMapping("/goods/list") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> goods(@RequestParam("channelId") long channelId) { return success(goods.list(channelId)); }
    @PostMapping("/goods/save") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> saveGoods(@Valid @RequestBody TicketGoodsService.Save req) { return success(goods.save(req)); }
    @GetMapping("/goods/price-preview") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> previewPrices(@RequestParam("channelId") long channelId,@RequestParam("goodsId") long goodsId,
            @RequestParam("startDate") @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam("endDate") @DateTimeFormat(iso=DateTimeFormat.ISO.DATE) LocalDate endDate) {
        return success(goods.previewPrices(channelId,goodsId,startDate,endDate));
    }
    @PostMapping("/goods/price-sync") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> syncPrices(@Valid @RequestBody TicketGoodsService.PriceSync req) {
        return success(goods.syncPrices(req));
    }
    @GetMapping("/product/list") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> products(@RequestParam("channelId") long channelId) { return success(catalog.products(channelId)); }
    @PostMapping("/product/save") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> saveProduct(@Valid @RequestBody TicketRequests.Product req) { return success(catalog.saveProduct(req)); }
    @org.springframework.beans.factory.annotation.Autowired private TicketScheduleService schedules;
    @GetMapping("/schedule/list") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> schedules(@RequestParam("channelId") long channelId,@RequestParam("productId") long productId,@RequestParam("month") String month) {
        return success(schedules.adminList(channelId,productId,month));
    }
    @PostMapping("/schedule/batch") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> saveSchedules(@Valid @RequestBody TicketRequests.ScheduleBatch req) { return success(schedules.saveBatch(req)); }
    @GetMapping("/support/list") @PreAuthorize("@ss.hasPermission('ticket:config:query')")
    public CommonResult<?> supports(@RequestParam("channelId") long channelId) { return success(catalog.supports(channelId)); }
    @PostMapping("/support/save") @PreAuthorize("@ss.hasPermission('ticket:config:update')")
    public CommonResult<?> saveSupport(@Valid @RequestBody TicketRequests.Support req) { return success(catalog.saveSupport(req)); }
    @org.springframework.beans.factory.annotation.Autowired private TicketUserService users;
    @org.springframework.beans.factory.annotation.Autowired private SecurityFrameworkService permissions;
    @GetMapping("/user/list") @PreAuthorize("@ss.hasPermission('ticket:order:query')")
    public CommonResult<?> users(@RequestParam(value="channelId",required=false) Long channelId,@RequestParam(value="keyword",required=false) String keyword,@RequestParam(value="page",defaultValue="1") int page,@RequestParam(value="pageSize",defaultValue="20") int pageSize) {
        return success(users.list(channelId,keyword,page,pageSize,permissions.hasPermission("ticket:order:visitor")));
    }
    @GetMapping("/user/orders") @PreAuthorize("@ss.hasPermission('ticket:order:query')")
    public CommonResult<?> userOrders(@RequestParam("channelId") long channelId,@RequestParam("userId") long userId,@RequestParam(value="page",defaultValue="1") int page) { return success(users.orders(channelId,userId,page)); }
    @GetMapping("/order/list") @PreAuthorize("@ss.hasPermission('ticket:order:query')")
    public CommonResult<?> orders(@RequestParam(value="channelId",required=false) Long channelId,@RequestParam(value="suffix",required=false) String suffix,
            @RequestParam(value="pickupType",required=false) String pickupType,@RequestParam(value="page",defaultValue="1") int page,
            @RequestParam(value="orderNo",required=false) String orderNo,@RequestParam(value="productName",required=false) String productName) {
        return success(orders.adminOrders(channelId,suffix,pickupType,page,orderNo,productName));
    }
    @PostMapping("/order/pickup") @PreAuthorize("@ss.hasPermission('ticket:order:pickup')")
    public CommonResult<?> pickup(@RequestParam("id") String id) { orders.pickup(id,getLoginUserId()); return success(true); }
    @PostMapping("/notify-paid") @PermitAll
    public CommonResult<?> notifyPaid(@Valid @RequestBody PayOrderNotifyReqDTO req) {
        TicketStore.require(req.getPayOrderId()!=null && req.getMerchantOrderId()!=null,"通知参数不完整");
        orders.sync(req.getMerchantOrderId(),req.getPayOrderId()); return success(true);
    }
}
