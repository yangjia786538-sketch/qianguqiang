package cn.iocoder.yudao.module.ticket.service;

import cn.iocoder.yudao.module.pay.api.refund.dto.PayRefundCreateReqDTO;
import cn.iocoder.yudao.module.pay.dal.dataobject.refund.PayRefundDO;
import cn.iocoder.yudao.module.pay.dal.mysql.refund.PayRefundMapper;
import cn.iocoder.yudao.module.pay.service.refund.PayRefundService;
import cn.iocoder.yudao.module.pay.service.order.PayOrderService;
import cn.iocoder.yudao.module.pay.service.app.PayAppService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import java.sql.Timestamp;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

/** Order-first locking serializes pickup, application and settlement. No network calls hold these locks. */
@Service
public class TicketRefundService {
    private final TicketStore db;
    private final TransactionTemplate tx;
    private final PayRefundService payments;
    private final PayRefundMapper refundMapper;
    private final PayOrderService orders;
    private final PayAppService apps;
    @Value("${qgq.ticket.simulated-payment:false}") private boolean simulation;
    @org.springframework.beans.factory.annotation.Autowired(required=false) private TicketPaymentSettingsService paymentSettings;
    private boolean simulationEnabled() { return paymentSettings==null?simulation:paymentSettings.isSimulated(); }
    public TicketRefundService(TicketStore db,PlatformTransactionManager manager,PayRefundService payments,
            PayRefundMapper refundMapper,PayOrderService orders,PayAppService apps) {
        this.db=db; this.tx=new TransactionTemplate(manager); this.payments=payments;
        this.refundMapper=refundMapper; this.orders=orders; this.apps=apps;
    }
    public static final String SUPPORT_REFUND_TEXT="如需退款，请联系客服并提供订单号，客服核实后原路全额退回，不收手续费。";
    /** Compatibility fields for order snapshots; there is no configurable refund policy. */
    public static Map<String,Object> policy(TicketStore db,long channel,long product) {
        db.tenant();
        return Map.of("enabled",true,"beforeMinutes",0,"feeBps",0,"text",SUPPORT_REFUND_TEXT);
    }
    private Map<String,Object> own(String appid,long buyer,String orderId,boolean lock) {
        var channel=db.channel(appid);
        return db.one("SELECT * FROM ticket_order WHERE tenant_id=? AND channel_id=? AND identity_id=? AND id=?"+(lock?" FOR UPDATE":""),db.tenant(),number(channel,"id"),buyer,orderId);
    }
    private String unavailable(Map<String,Object> o) {
        if(!"PAID".equals(o.get("status"))) return "仅已付款订单可退款";
        if(Boolean.TRUE.equals(o.get("pickedUp"))) return "已取票，请联系客服核实";
        if(!"NONE".equals(o.get("refundStatus"))) return "此订单已有退款记录，请查看处理结果";
        if(Boolean.TRUE.equals(o.get("simulatedPayment")) && !simulationEnabled()) return "模拟退款仅能在测试环境处理";
        if(refundAmount(o)<=0) return "订单无可退金额";
        return "";
    }
    static int refundAmount(Map<String,Object> o) {
        return Math.toIntExact(number(o,"amount"));
    }
    public Map<String,Object> detail(String appid,long buyer,String orderId) {
        var o=own(appid,buyer,orderId,false); var result=new LinkedHashMap<String,Object>();
        // Old mini-program versions also stop offering self-service applications.
        result.put("canApply",false); result.put("unavailableReason","如需退款，请联系客服并提供订单号。");
        result.put("amount",refundAmount(o));result.put("fee",number(o,"amount")-refundAmount(o));result.put("ruleText",SUPPORT_REFUND_TEXT);
        var rows=db.list("SELECT id,channel_name,amount,fee,reason,status,review_note,simulated_payment,error_message,created_at,completed_at FROM ticket_refund WHERE tenant_id=? AND order_id=?",db.tenant(),orderId);
        result.put("refund",rows.isEmpty()?null:rows.get(0)); return result;
    }
    private String checkedOrderId(String orderId) {
        require(orderId!=null && !orderId.isBlank() && orderId.trim().length()<=64,"请输入完整订单号");
        return orderId.trim();
    }
    private Map<String,Object> adminOrder(String orderId,Long channelId,boolean lock) {
        String id=checkedOrderId(orderId);
        return channelId==null
                ?db.one("SELECT * FROM ticket_order WHERE tenant_id=? AND id=?"+(lock?" FOR UPDATE":""),db.tenant(),id)
                :db.one("SELECT * FROM ticket_order WHERE tenant_id=? AND channel_id=? AND id=?"+(lock?" FOR UPDATE":""),db.tenant(),channelId,id);
    }
    public Map<String,Object> lookup(String orderId,Long channelId) {
        var o=adminOrder(orderId,channelId,false);
        var channel=db.one("SELECT name,appid FROM ticket_channel WHERE tenant_id=? AND id=?",db.tenant(),number(o,"channelId"));
        var result=new LinkedHashMap<String,Object>();
        for(String key:List.of("id","channelId","productName","sessionLabel","quantity","unit","amount","status","performanceDate","sessionTime","pickedUp","refundStatus","refundId","refundRuleText","guestNameMasked","guestMobileMasked","guestIdMasked","simulatedPayment")) result.put(key,o.get(key));
        result.put("channelName",string(o,"channelName").isBlank()?channel.get("name"):o.get("channelName"));
        result.put("appid",channel.get("appid"));
        String blocked=unavailable(o);result.put("canRefund",blocked.isEmpty());result.put("unavailableReason",blocked);
        result.put("refundAmount",refundAmount(o));return result;
    }
    /** Create and approve in one locked transaction; gateway calls happen after commit. */
    public String manual(String orderId,long channelId,long expectedAmount,String reason,long operator,String ip) {
        require(channelId>0 && expectedAmount>0,"请重新查询并核对订单金额");
        require(reason!=null && !reason.isBlank() && reason.trim().length()<=500,"请填写退款原因（最多500字）");
        String id=tx.execute(t -> {
            var o=adminOrder(orderId,channelId,true);
            require(number(o,"amount")==expectedAmount,"订单金额已变化，请重新查询核对");
            var existing=db.list("SELECT id,status FROM ticket_refund WHERE tenant_id=? AND order_id=?",db.tenant(),string(o,"id"));
            if(!existing.isEmpty()) {
                // A timeout or duplicate confirmation must never create a second refund.
                var saved=existing.get(0);
                require(Set.of("PROCESSING","SUCCESS","FAILED").contains(string(saved,"status")),"此订单已有退款记录，请在退款记录中处理");
                return string(saved,"id");
            }
            String blocked=unavailable(o);require(blocked.isEmpty(),blocked);
            String refundId="RF"+UUID.randomUUID().toString().replace("-","");
            var channel=db.one("SELECT name,appid FROM ticket_channel WHERE tenant_id=? AND id=?",db.tenant(),channelId);
            String name=string(o,"channelName").isBlank()?string(channel,"name"):string(o,"channelName");
            db.update("INSERT INTO ticket_refund(id,tenant_id,channel_id,channel_name,appid,order_id,identity_id,amount,fee,reason,status,review_note,reviewed_by,reviewed_at,simulated_payment) VALUES(?,?,?,?,?,?,?,?,?,?,\u0027PROCESSING\u0027,?,?,CURRENT_TIMESTAMP,?)",
                    refundId,db.tenant(),channelId,name,string(channel,"appid"),string(o,"id"),number(o,"identityId"),refundAmount(o),0,reason.trim(),"客服联系后后台发起",operator,o.get("simulatedPayment"));
            db.update("UPDATE ticket_order SET refund_status=\u0027PROCESSING\u0027,refund_id=?,refund_amount=? WHERE tenant_id=? AND id=?",refundId,refundAmount(o),db.tenant(),string(o,"id"));
            log(refundId,"MANUAL_REFUND",operator,reason.trim());return refundId;
        });
        dispatch(id,ip);return id;
    }
    public String apply(String appid,long buyer,String orderId,String reason) {
        require(reason!=null && !reason.trim().isEmpty() && reason.trim().length()<=500,"请填写退款原因（最多500字）");
        return tx.execute(t -> {
            var o=own(appid,buyer,orderId,true);
            var existing=db.list("SELECT id FROM ticket_refund WHERE tenant_id=? AND order_id=?",db.tenant(),orderId);
            if(!existing.isEmpty()) return string(existing.get(0),"id");
            String blocked=unavailable(o); require(blocked.isEmpty(),blocked);
            String id="RF"+UUID.randomUUID().toString().replace("-",""); int amount=refundAmount(o);
            String name=string(o,"channelName");
            if(name.isBlank()) name=string(db.one("SELECT name FROM ticket_channel WHERE tenant_id=? AND id=?",db.tenant(),number(o,"channelId")),"name");
            db.update("INSERT INTO ticket_refund(id,tenant_id,channel_id,channel_name,appid,order_id,identity_id,amount,fee,reason,simulated_payment) VALUES(?,?,?,?,?,?,?,?,?,?,?)",id,db.tenant(),number(o,"channelId"),name,appid,orderId,buyer,amount,number(o,"amount")-amount,reason.trim(),o.get("simulatedPayment"));
            db.update("UPDATE ticket_order SET refund_status='APPLIED',refund_id=?,refund_amount=? WHERE tenant_id=? AND id=?",id,amount,db.tenant(),orderId);
            log(id,"APPLY",buyer,reason.trim());return id;
        });
    }
    private void log(String id,String action,Long operator,String note) {
        db.update("INSERT INTO ticket_refund_log(tenant_id,refund_id,action,operator_id,note) VALUES(?,?,?,?,?)",db.tenant(),id,action,operator,Objects.toString(note,""));
    }
    public List<Map<String,Object>> list(Long channel,String status,int page) {
        return list(channel,status,page,null);
    }
    public List<Map<String,Object>> list(Long channel,String status,int page,String orderId) {
        require(page>=1 && page<=10000,"页码不正确");var args=new ArrayList<Object>(List.of(db.tenant()));
        String sql="SELECT r.*,o.product_name,o.session_label,o.amount AS paid_amount,o.picked_up,o.guest_name_masked,o.guest_mobile_masked,o.guest_id_masked FROM ticket_refund r JOIN ticket_order o ON o.tenant_id=r.tenant_id AND o.id=r.order_id WHERE r.tenant_id=?";
        if(channel!=null){sql+=" AND r.channel_id=?";args.add(channel);}
        if(orderId!=null && !orderId.isBlank()){sql+=" AND r.order_id=?";args.add(checkedOrderId(orderId));}
        if(status!=null && !status.isBlank()){require(Set.of("APPLIED","PROCESSING","SUCCESS","REJECTED","FAILED").contains(status),"退款状态不正确");sql+=" AND r.status=?";args.add(status);}
        sql+=" ORDER BY r.created_at DESC,r.id DESC LIMIT 20 OFFSET ?";args.add((page-1)*20);return db.list(sql,args.toArray());
    }
    public List<Map<String,Object>> logs(String id) {
        db.one("SELECT id FROM ticket_refund WHERE tenant_id=? AND id=?",db.tenant(),id);
        return db.list("SELECT action,operator_id,note,created_at FROM ticket_refund_log WHERE tenant_id=? AND refund_id=? ORDER BY id",db.tenant(),id);
    }
    public void review(String id,boolean approve,String note,long operator,String ip) {
        require(note==null || note.length()<=500,"审核说明最多500字");require(approve || (note!=null&&!note.isBlank()),"拒绝退款时请填写原因");
        tx.executeWithoutResult(t -> {
            var before=db.one("SELECT order_id FROM ticket_refund WHERE tenant_id=? AND id=?",db.tenant(),id);
            var o=db.one("SELECT * FROM ticket_order WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),string(before,"orderId"));
            var r=db.one("SELECT * FROM ticket_refund WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),id);
            require("APPLIED".equals(r.get("status")),"该申请已审核，请刷新列表");
            require("PAID".equals(o.get("status")) && !Boolean.TRUE.equals(o.get("pickedUp")),"订单状态已改变，无法审核退款");
            require(!Boolean.TRUE.equals(r.get("simulatedPayment")) || simulationEnabled(),"测试退款不能在正式环境处理");
            String state=approve?"PROCESSING":"REJECTED";
            db.update("UPDATE ticket_refund SET status=?,review_note=?,reviewed_by=?,reviewed_at=CURRENT_TIMESTAMP WHERE tenant_id=? AND id=?",state,Objects.toString(note,""),operator,db.tenant(),id);
            db.update("UPDATE ticket_order SET refund_status=? WHERE tenant_id=? AND id=?",state,db.tenant(),string(o,"id"));
            log(id,approve?"APPROVE":"REJECT",operator,note);
        });
        if(approve) dispatch(id,ip);
    }
    public void retry(String id,long operator,String ip) {
        tx.executeWithoutResult(t -> {
            var before=db.one("SELECT order_id FROM ticket_refund WHERE tenant_id=? AND id=?",db.tenant(),id);
            var o=db.one("SELECT * FROM ticket_order WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),string(before,"orderId"));
            var r=db.one("SELECT * FROM ticket_refund WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),id);
            require(Set.of("FAILED","PROCESSING").contains(string(r,"status")) && "PAID".equals(o.get("status"))&&!Boolean.TRUE.equals(o.get("pickedUp")),"当前退款不可重试");
            db.update("UPDATE ticket_refund SET status='PROCESSING',error_message='' WHERE tenant_id=? AND id=?",db.tenant(),id);
            db.update("UPDATE ticket_order SET refund_status='PROCESSING' WHERE tenant_id=? AND id=?",db.tenant(),string(o,"id"));log(id,"RETRY",operator,"沿用原退款单号");
        }); dispatch(id,ip);
    }
    /** Recover even if the gateway accepted a refund before our process could persist its ID. */
    public void dispatch(String id,String ip) {
        var r=db.one("SELECT * FROM ticket_refund WHERE tenant_id=? AND id=?",db.tenant(),id);
        if(!"PROCESSING".equals(r.get("status"))) return;
        if(Boolean.TRUE.equals(r.get("simulatedPayment"))) { require(simulationEnabled(),"模拟退款仅供测试"); settle(id,null,true,"");return; }
        var o=db.one("SELECT * FROM ticket_order WHERE tenant_id=? AND id=?",db.tenant(),string(r,"orderId"));
        try {
            var payment=orders.getOrder(number(o,"payOrderId"));
            require(payment!=null,"原支付记录不存在");
            PayRefundDO saved=refundMapper.selectByAppIdAndMerchantRefundId(payment.getAppId(),id);
            if(saved!=null && Integer.valueOf(10).equals(saved.getStatus())) {sync(id,saved.getId());return;}
            require(payment!=null && string(o,"id").equals(payment.getMerchantOrderId()) && number(o,"amount")==payment.getPrice()
                    && number(o,"identityId")==payment.getUserId() && number(o,"payChannelId")==payment.getChannelId()
                    && Objects.equals(apps.validPayApp(string(o,"payAppKey")).getId(),payment.getAppId()),"原支付记录校验失败");
            Long payId=payments.createRefund(new PayRefundCreateReqDTO().setAppKey(string(o,"payAppKey")).setUserIp(ip)
                    .setUserId(number(o,"identityId")).setUserType(1).setMerchantOrderId(string(o,"id")).setMerchantRefundId(id)
                    .setPrice(Math.toIntExact(number(r,"amount"))).setReason(string(r,"reason").substring(0,Math.min(128,string(r,"reason").length()))));
            db.update("UPDATE ticket_refund SET pay_refund_id=?,error_message='' WHERE tenant_id=? AND id=? AND status='PROCESSING'",payId,db.tenant(),id);
            sync(id,payId);
        } catch(Exception e) {
            // Timeouts are NOT a failed refund. Keep pickup locked and recover with the same refund ID.
            db.update("UPDATE ticket_refund SET error_message='支付结果待确认，系统将继续核对' WHERE tenant_id=? AND id=? AND status='PROCESSING'",db.tenant(),id);
            var payment=orders.getOrder(number(o,"payOrderId"));
            if(payment!=null) {var saved=refundMapper.selectByAppIdAndMerchantRefundId(payment.getAppId(),id);if(saved!=null) sync(id,saved.getId());}
        }
    }
    public void sync(String id,Long payId) {
        var r=db.one("SELECT * FROM ticket_refund WHERE tenant_id=? AND id=?",db.tenant(),id);
        if(Boolean.TRUE.equals(r.get("simulatedPayment"))) {require(payId==null,"模拟退款不接受支付通知");return;}
        if(payId==null && r.get("payRefundId")!=null)payId=number(r,"payRefundId");
        if(payId==null)return;
        var result=payments.getRefund(payId);var o=db.one("SELECT * FROM ticket_order WHERE tenant_id=? AND id=?",db.tenant(),string(r,"orderId"));
        require(result!=null && id.equals(result.getMerchantRefundId()) && string(o,"id").equals(result.getMerchantOrderId())
                && number(o,"payOrderId")==result.getOrderId() && number(o,"payChannelId")==result.getChannelId()
                && number(r,"amount")==result.getRefundPrice(),"退款结果与原订单不匹配");
        db.update("UPDATE ticket_refund SET pay_refund_id=? WHERE tenant_id=? AND id=?",payId,db.tenant(),id);
        if(Integer.valueOf(10).equals(result.getStatus()))settle(id,payId,true,"");
        else if(Integer.valueOf(20).equals(result.getStatus()))settle(id,payId,false,"支付渠道退款失败，请核对原支付配置后重试");
    }
    private void settle(String id,Long payId,boolean success,String error) {
        tx.executeWithoutResult(t -> {
            var before=db.one("SELECT order_id FROM ticket_refund WHERE tenant_id=? AND id=?",db.tenant(),id);
            var o=db.one("SELECT * FROM ticket_order WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),string(before,"orderId"));
            var r=db.one("SELECT * FROM ticket_refund WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),id);
            if("SUCCESS".equals(r.get("status")) || (!success && "FAILED".equals(r.get("status"))))return;
            require(Set.of("PROCESSING","FAILED").contains(string(r,"status")),"退款尚未经审核");
            require("PAID".equals(o.get("status")) && !Boolean.TRUE.equals(o.get("pickedUp")),"订单状态异常，需人工核对");
            String state=success?"SUCCESS":"FAILED";
            if(success) {
                boolean scheduled=o.get("scheduleId")!=null; long qty=number(o,"quantity");
                // Reversing sold inventory is idempotent; expired schedules remain blocked by their sale deadline.
                require(db.update("UPDATE "+(scheduled?"ticket_schedule":"ticket_product")+" SET sold=sold-? WHERE tenant_id=? AND id=? AND sold>=?",qty,db.tenant(),number(o,scheduled?"scheduleId":"productId"),qty)==1,"退款库存数据异常");
                db.update("UPDATE ticket_order SET status='REFUNDED' WHERE tenant_id=? AND id=?",db.tenant(),string(o,"id"));
            }
            db.update("UPDATE ticket_refund SET status=?,pay_refund_id=?,error_message=?,completed_at=? WHERE tenant_id=? AND id=?",state,payId,error,success?Timestamp.valueOf(TicketScheduleService.now()):null,db.tenant(),id);
            db.update("UPDATE ticket_order SET refund_status=? WHERE tenant_id=? AND id=?",state,db.tenant(),string(o,"id"));
            log(id,success?"SUCCESS":"FAILED",null,error);
        });
    }
    public void reconcile() {
        for(var row:db.list("SELECT id FROM ticket_refund WHERE tenant_id=? AND status IN ('PROCESSING','FAILED') ORDER BY synced_at,id LIMIT 50",db.tenant())) {
            String id=string(row,"id");try {var current=db.one("SELECT status FROM ticket_refund WHERE tenant_id=? AND id=?",db.tenant(),id);if("FAILED".equals(current.get("status")))sync(id,null);else dispatch(id,"127.0.0.1");}catch(Exception ignored){}finally{db.update("UPDATE ticket_refund SET synced_at=CURRENT_TIMESTAMP WHERE tenant_id=? AND id=?",db.tenant(),id);}
        }
    }
}
