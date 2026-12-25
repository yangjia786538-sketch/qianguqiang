package cn.iocoder.yudao.module.ticket.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.safety.Safelist;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

@Service
public class TicketAgreementService {
    private final TicketStore db;
    private final ObjectMapper json;
    public TicketAgreementService(TicketStore db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    // The two documents form one immutable release, matching the single login checkbox.
    public record Content(@NotNull @Size(max=100) String operator,
                          @NotNull @Size(max=40) String phone,
                          @NotNull @Size(max=120) @Email String email,
                          @NotNull @Size(max=60000) String terms,
                          @NotNull @Size(max=60000) String privacy) {}
    public record Save(@NotNull @Positive Long channelId, @NotNull @PositiveOrZero Long revision,
                       @NotNull @Valid Content content, @Size(max=10) String effectiveDate) {}
    public record Version(long version, String effectiveDate, String publishedAt, Content content) {}
    // Keep v0 frozen. Older packages contain this text and send no consent evidence.
    private static final Content ORIGINAL = new Content("", "", "",
            "<p>本协议适用于本小程序提供的门票预订、订单查询、取票和售后服务。</p><h3>服务提供方与选择权</h3><p>本小程序由小程序详情页公示的主体运营。你可以先浏览门票、阅读购票须知或咨询客服。若暂不同意本协议或隐私政策，可以返回继续浏览。</p><h3>登录与账号</h3><p>使用手机号快捷登录前，请阅读并自行选择是否同意本协议和隐私政策。首次登录时系统会创建账号。订单归属于当前小程序账号，请妥善保管账号和取票凭证。</p><h3>预订与支付</h3><p>请核对演出日期、场次、票档、数量、价格和使用条件，并如实填写取票人资料。代他人购票前，请告知对方信息用途并取得其同意。请在订单有效期内完成支付，已扣款但状态未更新时请先核实，避免重复支付。</p><h3>取票与售后</h3><p>请按订单中的取票说明到现场领取门票。不同门票的使用条件和退改规则可能不同，请下单前查看对应的购票须知。需要协助时，请通过客服入口提供订单号，以便核实处理。</p><h3>账号安全与争议处理</h3><p>请勿冒用他人身份、干扰售票或虚假下单。若发现账号异常或对服务有异议，请及时联系客服。双方可协商解决，或依法通过投诉、诉讼等途径处理。</p>",
            "<p>你可以先阅读本政策。打开或关闭本页不会改变你的同意选项。</p><h3>谁在处理你的信息</h3><p>本小程序详情页公示的运营主体负责处理你的个人信息。你可以通过下方“联系客服”与运营方联系。浏览门票、阅读协议和咨询客服无需授权登录手机号。</p><h3>账号与手机号</h3><p>你勾选同意并主动授权后，我们使用本小程序内的用户标识（OpenID）识别账号和订单，获取并绑定授权手机号用于账号登录。手机号不会用于合并其他账号的订单，也不会替代取票人手机号。拒绝授权可继续浏览，暂时无法登录购票或查询本人订单。</p><h3>实名购票与现场取票</h3><p>下单时需填写一位取票人的姓名、手机号和身份证号，用于实名登记、必要联系及现场核对。身份证号属于敏感信息，泄露可能导致身份被冒用。请确认资料准确并妥善保管取票凭证。代他人购票须先取得对方同意。</p><h3>支付与售后</h3><p>为完成支付和退款，我们将必要的订单编号、金额和用户标识等提交给支付服务方，并记录支付和退款结果。客服处理售后时会根据订单号核对订单信息。</p><h3>保存与保护</h3><p>本机保存登录凭证，退出登录会清除该凭证。取票人完整资料在服务端加密保存，订单页面展示脱敏信息，授权工作人员查看完整资料时需记录用途。我们按提供服务、处理售后及依法留存交易记录所需的期限保存相关信息。</p><h3>如何管理个人信息</h3><p>你可以在“我的”查看账号、订单或退出登录。如需查阅、复制、更正、删除个人信息，撤回同意或申请注销账号，请联系客服说明需求。我们会在核实身份后依法处理。退出登录不会自动删除账号和订单。</p>");
    private static final Version DEFAULT = new Version(0, "", "", ORIGINAL);
    private static final Safelist FORMATTING = Safelist.none().addTags(
            "p","br","strong","b","em","i","u","s","h1","h2","h3","h4","h5","h6","ul","ol","li","blockquote");
    private String clean(String html) {
        return Jsoup.clean(html, "", FORMATTING, new Document.OutputSettings().prettyPrint(false));
    }
    private String encode(Content content) {
        try { return json.writeValueAsString(content); }
        catch (JsonProcessingException error) { throw new IllegalStateException("协议保存失败",error); }
    }
    private Content decode(Map<String,Object> row) {
        try { return json.readValue(string(row,"contentJson"),Content.class); }
        catch (JsonProcessingException error) { throw new IllegalStateException("协议读取失败",error); }
    }
    private Version fromRow(Map<String,Object> row) {
        return new Version(number(row,"versionNo"),string(row,"effectiveDate"),string(row,"publishedAt"),decode(row));
    }
    private void channel(long id, boolean lock) {
        db.one("SELECT id FROM ticket_channel WHERE tenant_id=? AND id=?"+(lock?" FOR UPDATE":""),db.tenant(),id);
    }
    private Version active(long id, LocalDate today, boolean lock) {
        var rows = db.list("SELECT * FROM ticket_agreement_version WHERE tenant_id=? AND channel_id=? AND cancelled=false "+
                "AND effective_date<=? ORDER BY version_no DESC LIMIT 1"+(lock?" FOR UPDATE":""),db.tenant(),id,today);
        return rows.isEmpty()?DEFAULT:fromRow(rows.get(0));
    }
    public Version current(String appid) {
        return active(number(db.channel(appid),"id"),TicketScheduleService.now().toLocalDate(),false);
    }
    public Version history(long id, long version) {
        channel(id,false);
        if(version==0) return DEFAULT;
        return fromRow(db.one("SELECT * FROM ticket_agreement_version WHERE tenant_id=? AND channel_id=? AND version_no=?",
                db.tenant(),id,version));
    }
    private List<Map<String,Object>> drafts(long id) {
        return db.list("SELECT * FROM ticket_agreement_draft WHERE tenant_id=? AND channel_id=?",db.tenant(),id);
    }
    @Transactional(readOnly=true)
    public Map<String,Object> get(long id) {
        channel(id,false);
        var today = TicketScheduleService.now().toLocalDate();
        var current = active(id,today,false);
        var drafts = drafts(id);
        var row = drafts.isEmpty()?null:drafts.get(0);
        var history = db.list("SELECT version_no,published_at,effective_date,cancelled,published_by FROM ticket_agreement_version "+
                "WHERE tenant_id=? AND channel_id=? ORDER BY version_no DESC",db.tenant(),id);
        for(var item:history) {
            item.put("publishedAt",string(item,"publishedAt"));
            item.put("effectiveDate",string(item,"effectiveDate"));
        }
        return Map.of("draft",row==null?ORIGINAL:decode(row),"revision",row==null?0L:number(row,"revision"),
                "effectiveDate",row==null?"":string(row,"effectiveDate"),"updatedAt",row==null?"":string(row,"updatedAt"),
                "active",current,"history",history,"today",today.toString());
    }
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> write(Save req, boolean publish, long userId) {
        long id=req.channelId();
        channel(id,true);
        var drafts=drafts(id);
        long revision=drafts.isEmpty()?0:number(drafts.get(0),"revision");
        require(revision==req.revision(),"协议已被其他人更新，请重新加载后再操作");
        var now=TicketScheduleService.now().withNano(0);
        LocalDate date=null;
        if(req.effectiveDate()!=null && !req.effectiveDate().isBlank()) {
            try { date=LocalDate.parse(req.effectiveDate()); }
            catch(DateTimeParseException e) { throw cn.iocoder.yudao.framework.common.exception.util.ServiceExceptionUtil.exception0(400,"生效日期格式不正确"); }
            require(!date.isBefore(now.toLocalDate()),"生效日期不能早于今天");
        }
        var body=req.content();
        var content=new Content(body.operator().strip(),body.phone().strip(),body.email().strip(),clean(body.terms()),clean(body.privacy()));
        if(publish) {
            require(!content.operator().isBlank(),"请填写运营主体全称");
            require(!content.phone().isBlank() || !content.email().isBlank(),"请填写联系电话或邮箱");
            require(!Jsoup.parse(content.terms()).text().isBlank() && !Jsoup.parse(content.privacy()).text().isBlank(),
                    "用户服务协议和隐私政策均不能为空");
        }
        var payload=encode(content);
        if(drafts.isEmpty()) {
            db.update("INSERT INTO ticket_agreement_draft(tenant_id,channel_id,revision,content_json,effective_date,updated_at) VALUES(?,?,1,?,?,?)",
                    db.tenant(),id,payload,publish?null:date,now);
        } else {
            db.update("UPDATE ticket_agreement_draft SET revision=revision+1,content_json=?,effective_date=?,updated_at=? WHERE tenant_id=? AND channel_id=?",
                    payload,publish?null:date,now,db.tenant(),id);
        }
        if(publish) {
            // One pending publication per app. Superseded schedules must never reappear.
            db.update("UPDATE ticket_agreement_version SET cancelled=true WHERE tenant_id=? AND channel_id=? AND effective_date>? AND cancelled=false",
                    db.tenant(),id,now.toLocalDate());
            long version=number(db.one("SELECT COALESCE(MAX(version_no),0) AS last_version FROM ticket_agreement_version WHERE tenant_id=? AND channel_id=?",
                    db.tenant(),id),"lastVersion")+1;
            db.update("INSERT INTO ticket_agreement_version(tenant_id,channel_id,version_no,content_json,effective_date,published_at,published_by) VALUES(?,?,?,?,?,?,?)",
                    db.tenant(),id,version,payload,date==null?now.toLocalDate():date,now,userId);
        }
        return get(id);
    }

    public void validateConsent(String appid, Long version, Boolean accepted) {
        validate(current(appid).version(),version,accepted);
    }
    private void validate(long active, Long version, Boolean accepted) {
        if(version==null && accepted==null) {
            require(active==0,"协议已更新，请更新小程序后再登录");
            return;
        }
        require(Boolean.TRUE.equals(accepted) && version!=null && version==active,
                "协议版本已更新，请重新打开登录页，阅读并勾选最新协议");
    }
    // Called inside the phone binding transaction. Use a current read after the external phone exchange.
    public void record(long channelId, long buyer, Long version, Boolean accepted) {
        channel(channelId,true);
        var now=TicketScheduleService.now();
        validate(active(channelId,now.toLocalDate(),true).version(),version,accepted);
        if(version==null) return;
        require(db.update("INSERT INTO ticket_agreement_consent(tenant_id,channel_id,identity_id,version_no,accepted_at) "+
                "SELECT tenant_id,channel_id,id,?,? FROM ticket_identity WHERE tenant_id=? AND channel_id=? AND id=?",
                version,now,db.tenant(),channelId,buyer)==1,"账号与当前小程序不匹配");
    }
    public List<Map<String,Object>> consents(long id,int page) {
        channel(id,false);
        require(page>0 && page<=100000,"页码不正确");
        var rows=db.list("SELECT identity_id,version_no,accepted_at FROM ticket_agreement_consent WHERE tenant_id=? AND channel_id=? "+
                "ORDER BY id DESC LIMIT 21 OFFSET ?",db.tenant(),id,(page-1)*20);
        for(var row:rows) row.put("acceptedAt",string(row,"acceptedAt"));
        return rows;
    }
}
