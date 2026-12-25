package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.framework.common.enums.UserTypeEnum;
import cn.iocoder.yudao.module.pay.api.order.dto.PayOrderCreateReqDTO;
import cn.iocoder.yudao.module.pay.controller.admin.order.vo.PayOrderSubmitReqVO;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import cn.iocoder.yudao.module.pay.service.channel.PayChannelService;
import cn.iocoder.yudao.module.pay.framework.pay.core.client.impl.weixin.WxPayClientConfig;
import cn.iocoder.yudao.module.pay.enums.order.PayOrderStatusEnum;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

@Service
public class TicketOrderService {
    private final TicketStore db;
    private final PayOrderService pay;
    @org.springframework.beans.factory.annotation.Autowired private TicketGuestService guests;
    private final PayAppService apps;
    private final PayChannelService channels;
    @Value("${qgq.ticket.merchant-id:}") private String merchantId;
    @Value("${qgq.ticket.simulated-payment:false}") private boolean simulatedPayment;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private TicketPaymentSettingsService paymentSettings;
    private boolean simulationEnabled() { return paymentSettings==null?simulatedPayment:paymentSettings.isSimulated(); }
    @Value("${qgq.ticket.completion-after-minutes:120}") private int completionAfterMinutes=120;
    static final String PUBLIC_COLUMNS="id,channel_id,product_name,session_label,quantity,amount,status,pickup_type,pickup_suffix,picked_up,created_at,expires_at,paid_at,simulated_payment,schedule_id,performance_date,session_time,unit,adult_count,discount_count,eligibility,experience,refund_enabled,refund_before_minutes,refund_fee_bps,refund_rule_text,refund_status,refund_id,refund_amount,channel_name,guest_name_masked,guest_mobile_masked,guest_id_masked";
    public record PaymentResult(Integer status,String displayContent,boolean simulated) {}
    private static boolean isSimulated(Map<String,Object> order) { return Boolean.TRUE.equals(order.get("simulatedPayment")); }

    public TicketOrderService(TicketStore db, PayOrderService pay, PayAppService apps, PayChannelService channels) {
        this.db=db; this.pay=pay; this.apps=apps; this.channels=channels;
    }
    private Map<String,Object> identity(String appid, long buyer) {
        var channel=db.channel(appid);
        return db.one("SELECT * FROM ticket_identity WHERE tenant_id=? AND channel_id=? AND id=?",db.tenant(),number(channel,"id"),buyer);
    }
    private Map<String,Object> lock(String id) {
        return db.one("SELECT * FROM ticket_order WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),id);
    }
    private long paymentChannel(String appKey, String appid, boolean historical) {
        var app=apps.validPayApp(appKey);
        var channel=channels.validPayChannel(app.getId(),"wx_lite");
        require(channel.getConfig() instanceof WxPayClientConfig,"小程序支付渠道配置不正确");
        var config=(WxPayClientConfig)channel.getConfig();
        if(config.getCredentialRef()!=null) {
            require(paymentSettings!=null,"请先配置收款商户");
            paymentSettings.validatePayment(channel,appid,appKey,historical);
        } else {
            String merchant=paymentSettings==null?merchantId:paymentSettings.merchantId(merchantId);
            require(merchant!=null && !merchant.isBlank() && appid.equals(config.getAppId()) && merchant.equals(config.getMchId()),"支付渠道与小程序或商户号不匹配");
        }
        return channel.getId();
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> create(long buyer, TicketRequests.CreateOrder r, String ip) {
        // Validate here as well as at the HTTP boundary: jobs and internal callers use this service.
        require(r.quantity()>=1 && r.quantity()<=10,"每单可购买1至10份");
        require(Set.of("PHONE","ID").contains(Objects.toString(r.pickupType(),"")),"请选择正确的取票方式");
        require(r.pickupSuffix()!=null && r.pickupSuffix().matches(
                "PHONE".equals(r.pickupType()) ? "[0-9]{6}" : "[0-9]{5}[0-9Xx]"),"请填写正确的取票后六位");
        var who=identity(r.appid(),buyer);
        // Serialize requests for one buyer. A retry must refer to exactly the same purchase.
        db.one("SELECT id FROM ticket_identity WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),buyer);
        var existing=db.list("SELECT * FROM ticket_order WHERE tenant_id=? AND identity_id=? AND request_key=?",db.tenant(),buyer,r.requestKey());
        if(!existing.isEmpty()) {
            var o=existing.get(0);
            require(number(o,"productId")==r.productId() && number(o,"quantity")==r.quantity()
                    && Objects.equals(o.get("scheduleId")==null?null:number(o,"scheduleId"),r.scheduleId())
                    && r.pickupType().equals(o.get("pickupType")) && r.pickupSuffix().equalsIgnoreCase(string(o,"pickupSuffix")),"此请求编号已用于另一笔订单");
            return get(r.appid(),buyer,string(o,"id"));
        }
        long channelId=number(who,"channelId");
        var channel=db.channel(r.appid());
        var product=db.one("SELECT * FROM ticket_product WHERE tenant_id=? AND channel_id=? AND id=? AND enabled=true FOR UPDATE",db.tenant(),channelId,r.productId());
        boolean scheduled=Boolean.TRUE.equals(product.get("scheduled"));
        require(scheduled==(r.scheduleId()!=null),scheduled?"请选择演出日期和场次":"这张门票无需选择排期");
        Map<String,Object> slot=null;
        LocalDateTime current=TicketScheduleService.now();
        if(scheduled) {
            slot=db.one("SELECT * FROM ticket_schedule WHERE tenant_id=? AND channel_id=? AND product_id=? AND id=? AND enabled=true FOR UPDATE",db.tenant(),channelId,r.productId(),r.scheduleId());
            require(((Timestamp)slot.get("saleEndAt")).toLocalDateTime().isAfter(current),"这个场次已停售，请重新选择");
        }
        var inventory=scheduled?slot:product;
        require(number(inventory,"stock")-number(inventory,"held")-number(inventory,"sold")>=r.quantity(),"余票不足");
        String payAppKey=string(channel,"payAppKey");
        boolean simulatedPayment=simulationEnabled();
        long payChannelId=simulatedPayment ? 0 : paymentChannel(payAppKey,r.appid(),false);
        int amount=Math.toIntExact(Math.multiplyExact(number(inventory,"price"),r.quantity()));
        LocalDateTime expires=current.plusMinutes(15);
        if(scheduled && ((Timestamp)slot.get("saleEndAt")).toLocalDateTime().isBefore(expires)) expires=((Timestamp)slot.get("saleEndAt")).toLocalDateTime();
        String id="QGQ"+UUID.randomUUID().toString().replace("-","");
        db.update("INSERT INTO ticket_order(id,tenant_id,channel_id,identity_id,product_id,product_name,session_label,quantity,amount,request_key,pay_app_key,pay_channel_id,appid,pickup_type,pickup_suffix,expires_at,simulated_payment) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                id,db.tenant(),channelId,buyer,r.productId(),string(product,"name"),scheduled?slot.get("performanceDate")+" "+string(slot,"sessionTime"):string(product,"sessionLabel"),r.quantity(),amount,r.requestKey(),payAppKey,payChannelId,r.appid(),r.pickupType(),r.pickupSuffix().toUpperCase(Locale.ROOT),Timestamp.valueOf(expires),simulatedPayment);
        db.update("UPDATE ticket_order SET schedule_id=?,performance_date=?,session_time=?,unit=?,adult_count=?,discount_count=?,eligibility=?,experience=? WHERE tenant_id=? AND id=?",
                r.scheduleId(),scheduled?slot.get("performanceDate"):null,scheduled?string(slot,"sessionTime"):"",string(product,"unit"),number(product,"adultCount"),number(product,"discountCount"),string(product,"eligibility"),string(product,"experience"),db.tenant(),id);
        var rule=TicketRefundService.policy(db,channelId,r.productId());
        db.update("UPDATE ticket_order SET refund_enabled=?,refund_before_minutes=?,refund_fee_bps=?,refund_rule_text=?,channel_name=? WHERE tenant_id=? AND id=?",
                rule.get("enabled"),rule.get("beforeMinutes"),rule.get("feeBps"),rule.get("text"),string(channel,"name"),db.tenant(),id);
        String inventoryTable=scheduled?"ticket_schedule":"ticket_product";
        require(db.update("UPDATE "+inventoryTable+" SET held=held+? WHERE tenant_id=? AND id=? AND stock-held-sold>=?",r.quantity(),db.tenant(),scheduled?r.scheduleId():r.productId(),r.quantity())==1,"余票不足");
        if(simulatedPayment) return get(r.appid(),buyer,id);
        String title=string(product,"name");
        Long payId=pay.createOrder(new PayOrderCreateReqDTO().setAppKey(payAppKey).setUserIp(ip)
                .setUserId(buyer).setUserType(UserTypeEnum.MEMBER.getValue()).setMerchantOrderId(id)
                .setSubject(title.substring(0,Math.min(32,title.length()))).setBody("现场取票").setPrice(amount).setExpireTime(expires));
        db.update("UPDATE ticket_order SET pay_order_id=? WHERE tenant_id=? AND id=?",payId,db.tenant(),id);
        return get(r.appid(),buyer,id);
    }
    /** The HTTP checkout always requires a visitor. The legacy create entry remains for internal historical-order tests. */
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> createWithGuest(long buyer,TicketRequests.CreateOrder r,String ip) {
        var guest=TicketGuestService.validate(r.guest());
        guests.prepare();
        var who=identity(r.appid(),buyer);
        db.one("SELECT id FROM ticket_identity WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),buyer);
        var existing=db.list("SELECT id FROM ticket_order WHERE tenant_id=? AND identity_id=? AND request_key=?",db.tenant(),buyer,r.requestKey());
        if(!existing.isEmpty()) require(guests.matches(string(existing.get(0),"id"),guest),"此请求编号已用于不同游客，请刷新后重试");
        // The full mobile number is authoritative; no client-selected lookup suffix is trusted.
        var normalized=new TicketRequests.CreateOrder(r.appid(),r.productId(),r.quantity(),r.requestKey(),"PHONE",guest.mobile().substring(5),r.scheduleId(),guest);
        var order=create(buyer,normalized,ip);
        if(existing.isEmpty())guests.save(string(order,"id"),guest);
        return get(r.appid(),buyer,string(order,"id"));
    }
    private void finishInventory(Map<String,Object> order, boolean paid) {
        boolean scheduled=order.get("scheduleId")!=null;
        String table=scheduled?"ticket_schedule":"ticket_product";
        long quantity=number(order,"quantity"), inventoryId=number(order,scheduled?"scheduleId":"productId");
        require(db.update("UPDATE "+table+" SET held=held-?,sold=sold+? WHERE tenant_id=? AND id=? AND held>=?",
                quantity,paid?quantity:0,db.tenant(),inventoryId,quantity)==1,"库存占用异常");
    }
    @Transactional(rollbackFor=Exception.class)
    public PaymentResult submit(String appid, long buyer, String id, String ip) {
        var who=identity(appid,buyer);
        var order=lock(id);
        require(number(order,"identityId")==buyer && number(order,"channelId")==number(who,"channelId"),"订单不存在或不可访问");
        if(isSimulated(order)) {
            require(simulationEnabled(),"模拟支付已关闭，这笔测试订单不能用于正式付款");
            if("PAID".equals(order.get("status"))) return new PaymentResult(10,null,true);
            require("WAITING".equals(order.get("status")),"此订单不能再次支付");
            require(((Timestamp)order.get("expiresAt")).toLocalDateTime().isAfter(TicketScheduleService.now()),"订单已过支付期限，请刷新订单");
            // Only the server can mark a stored simulation order paid; never call a gateway.
            db.update("UPDATE ticket_order SET status='PAID',paid_at=CURRENT_TIMESTAMP WHERE tenant_id=? AND id=?",db.tenant(),id);
            finishInventory(order,true);
            return new PaymentResult(10,null,true);
        }
        require("WAITING".equals(order.get("status")),"此订单不能再次支付");
        require(((Timestamp)order.get("expiresAt")).toLocalDateTime().isAfter(TicketScheduleService.now()),"订单已过支付期限，请刷新订单");
        long configured=paymentChannel(string(order,"payAppKey"),appid,true);
        require(configured==number(order,"payChannelId"),"支付配置已变更，请联系客服");
        var result=pay.submitOrder(new PayOrderSubmitReqVO().setId(number(order,"payOrderId")).setChannelCode("wx_lite")
                .setChannelExtras(Map.of("openid",string(who,"openid"))),ip);
        return new PaymentResult(result.getStatus(),result.getDisplayContent(),false);
    }
    public Map<String,Object> get(String appid,long buyer,String id) {
        var who=identity(appid,buyer);
        return TicketOrderCompletion.decorate(db.one("SELECT "+PUBLIC_COLUMNS+" FROM ticket_order WHERE tenant_id=? AND channel_id=? AND identity_id=? AND id=?",db.tenant(),number(who,"channelId"),buyer,id),TicketScheduleService.now(),completionAfterMinutes);
    }
    public List<Map<String,Object>> mine(String appid,long buyer,int page) {
        return mine(appid,buyer,page,"ALL","");
    }
    public List<Map<String,Object>> mine(String appid,long buyer,int page,String state,String query) {
        var who=identity(appid,buyer);
        require(page>=1 && page<=10000,"页码不正确");
        LocalDateTime current=TicketScheduleService.now();
        String cutoff=TicketOrderCompletion.cutoff(current,completionAfterMinutes);
        String filter=Objects.toString(state,"ALL");
        String search=Objects.toString(query,"").trim();
        require(search.length()<=80,"搜索内容最多80个字符");
        List<Object> args=new ArrayList<>(List.of(db.tenant(),number(who,"channelId"),buyer));
        String sql="SELECT "+PUBLIC_COLUMNS+" FROM ticket_order WHERE tenant_id=? AND channel_id=? AND identity_id=?";
        sql+=switch(filter) {
            case "ALL" -> "";
            case "WAITING" -> " AND status='WAITING'";
            case "PAID","READY" -> {args.add(cutoff);yield " AND status='PAID' AND refund_status IN ('NONE','REJECTED') AND NOT "+TicketOrderCompletion.dueSql();}
            case "REFUND" -> " AND refund_status<>'NONE'";
            case "COMPLETED","PICKED" -> {args.add(cutoff);yield " AND status='PAID' AND refund_status IN ('NONE','REJECTED') AND "+TicketOrderCompletion.dueSql();}
            case "CLOSED" -> " AND status='CLOSED'";
            default -> throw cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0(400,"订单分类不正确");
        };
        if(!search.isEmpty()) {
            // LOCATE treats %, _ and quotes as literal input, not LIKE wildcards or SQL.
            sql+=" AND (LOCATE(?,product_name)>0 OR LOCATE(?,id)>0)"; args.add(search); args.add(search);
        }
        sql+=" ORDER BY created_at DESC,id DESC LIMIT 20 OFFSET ?"; args.add((page-1)*20);
        return db.list(sql,args.toArray()).stream().map(row->TicketOrderCompletion.decorate(row,current,completionAfterMinutes)).toList();
    }
    public Map<String,Object> summary(String appid,long buyer) {
        var who=identity(appid,buyer);
        var result=db.one("SELECT COUNT(*) AS total,"
                +"COALESCE(SUM(CASE WHEN status='WAITING' THEN 1 ELSE 0 END),0) AS waiting,"
                +"COALESCE(SUM(CASE WHEN status='PAID' AND refund_status IN ('NONE','REJECTED') AND time_completed=0 THEN 1 ELSE 0 END),0) AS paid,"
                +"COALESCE(SUM(CASE WHEN status='PAID' AND refund_status IN ('NONE','REJECTED') AND time_completed=1 THEN 1 ELSE 0 END),0) AS completed,"
                +"COALESCE(SUM(CASE WHEN refund_status<>'NONE' THEN 1 ELSE 0 END),0) AS refunds,"
                +"COALESCE(SUM(CASE WHEN status='CLOSED' THEN 1 ELSE 0 END),0) AS closed "
                +"FROM (SELECT status,refund_status,CASE WHEN "+TicketOrderCompletion.dueSql()+" THEN 1 ELSE 0 END AS time_completed FROM ticket_order WHERE tenant_id=? AND channel_id=? AND identity_id=?) scoped_orders",
                TicketOrderCompletion.cutoff(TicketScheduleService.now(),completionAfterMinutes),db.tenant(),number(who,"channelId"),buyer);
        result.put("ready",result.get("paid"));result.put("picked",result.get("completed"));
        return result;
    }
    public List<Map<String,Object>> adminOrders(Long channelId, String suffix, String pickupType, int page) {
        return adminOrders(channelId,suffix,pickupType,page,null,null);
    }

    static String orderFilters(String orderNo, String productName, List<Object> args) {
        String id = Objects.toString(orderNo, "").trim();
        String name = Objects.toString(productName, "").trim();
        require(id.length() <= 80, "订单编号最多80个字符");
        require(name.length() <= 80, "门票名称最多80个字符");
        String sql = "";
        if (!id.isEmpty()) {
            sql += " AND LOCATE(UPPER(?),UPPER(id))>0";
            args.add(id);
        }
        if (!name.isEmpty()) {
            sql += " AND LOCATE(LOWER(?),LOWER(product_name))>0";
            args.add(name);
        }
        return sql;
    }

    public List<Map<String,Object>> adminOrders(Long channelId, String suffix, String pickupType, int page,
                                                 String orderNo, String productName) {
        require(page>=1 && page<=10000,"页码不正确");
        List<Object> args=new ArrayList<>(List.of(db.tenant()));
        String sql="SELECT "+PUBLIC_COLUMNS+" FROM ticket_order WHERE tenant_id=?";
        if(channelId!=null) { sql+=" AND channel_id=?"; args.add(channelId); }
        if(suffix!=null && !suffix.isBlank()) {
            require(suffix.matches("[0-9]{5}[0-9Xx]"),"请输入完整后六位");
            sql+=" AND pickup_suffix=?"; args.add(suffix.toUpperCase(Locale.ROOT));
        }
        if(pickupType!=null && !pickupType.isBlank()) {
            require(Set.of("PHONE","ID").contains(pickupType),"取票类型不正确");
            sql+=" AND pickup_type=?"; args.add(pickupType);
        }
        sql+=orderFilters(orderNo,productName,args);
        sql+=" ORDER BY created_at DESC,id DESC LIMIT 20 OFFSET ?"; args.add((page-1)*20);
        return db.list(sql,args.toArray());
    }
    @Transactional(rollbackFor=Exception.class)
    public void pickup(String id, long operator) {
        var order=lock(id);
        require(!isSimulated(order) || simulationEnabled(),"模拟订单仅能在模拟支付模式下测试取票");
        require("PAID".equals(order.get("status")),"仅已付款且未退款的订单可取票");
        require(!Boolean.TRUE.equals(order.get("pickedUp")),"此订单已取票，请勿重复交票");
        require(Set.of("NONE","REJECTED").contains(string(order,"refundStatus")),"此订单正在处理退款或已经退款，不能交票");
        db.update("UPDATE ticket_order SET picked_up=true,picked_at=CURRENT_TIMESTAMP,picked_by=? WHERE tenant_id=? AND id=?",operator,db.tenant(),id);
        db.update("INSERT INTO ticket_pickup_log(tenant_id,order_id,operator_id) VALUES(?,?,?)",db.tenant(),id,operator);
    }
    /** The notify request is only a wake-up signal. The stored payment is authoritative. */
    @Transactional(rollbackFor=Exception.class)
    public void sync(String id, Long notifiedPayId) {
        var order=lock(id);
        if(isSimulated(order)) {
            require(notifiedPayId==null,"模拟订单不接受微信支付通知");
            if("WAITING".equals(order.get("status")) && !((Timestamp)order.get("expiresAt")).toLocalDateTime().isAfter(TicketScheduleService.now())) {
                db.update("UPDATE ticket_order SET status='CLOSED' WHERE tenant_id=? AND id=?",db.tenant(),id);
                finishInventory(order,false);
            }
            return;
        }
        long payId=number(order,"payOrderId");
        require(notifiedPayId==null || notifiedPayId==payId,"支付单与订单不匹配");
        if(!"WAITING".equals(order.get("status"))) return;
        pay.syncOrderQuietly(payId);
        var paid=pay.getOrder(payId);
        require(paid!=null && id.equals(paid.getMerchantOrderId()) && number(order,"amount")==paid.getPrice()
                && number(order,"identityId")==paid.getUserId(),"支付单校验失败");
        if(PayOrderStatusEnum.isSuccess(paid.getStatus())) {
            require(number(order,"payChannelId")==paid.getChannelId(),"支付渠道不匹配");
            db.update("UPDATE ticket_order SET status='PAID',paid_at=? WHERE tenant_id=? AND id=?",Timestamp.valueOf(paid.getSuccessTime()),db.tenant(),id);
            finishInventory(order,true);
        } else if(((Timestamp)order.get("expiresAt")).toLocalDateTime().isBefore(TicketScheduleService.now())) {
            pay.closeOrder(payId);
            paid=pay.getOrder(payId);
            // closeOrder can discover a late successful payment. Let the next pass confirm it.
            if(!PayOrderStatusEnum.isClosed(paid.getStatus())) return;
            db.update("UPDATE ticket_order SET status='CLOSED' WHERE tenant_id=? AND id=?",db.tenant(),id);
            finishInventory(order,false);
        }
    }
}
