package cn.iocoder.yudao.module.ticket.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

@Service
public class TicketHomeService {
    private final TicketStore db;
    private final ObjectMapper json;
    public TicketHomeService(TicketStore db,ObjectMapper json){this.db=db;this.json=json;}
    public record Config(@NotNull @Size(max=500) @Pattern(regexp=TicketRequests.IMAGE_URL) String bannerUrl,
        @NotNull @Size(max=60) String title,@NotNull @Size(max=100) String subtitle,
        @NotNull Boolean showTitle,@NotNull Boolean showSubtitle,
        @NotNull @Min(0) @Max(100) Integer imagePosition,@NotNull Boolean motion,
        @NotBlank @Size(max=12) String buttonText,@Positive Long targetProductId) {}
    public record Save(@NotNull Long channelId,@NotNull @Min(0) Long revision,@NotNull @Valid Config config) {}
    public record Publish(@NotNull Long channelId,@NotNull @Min(0) Long revision) {}
    private Map<String,Object> channel(long id,boolean lock){return db.one("SELECT * FROM ticket_channel WHERE tenant_id=? AND id=?"+(lock?" FOR UPDATE":""),db.tenant(),id);}
    private Config fallback(Map<String,Object> channel){return new Config(string(channel,"bannerUrl"),string(channel,"name"),"赴一场穿越千年的相遇",true,true,50,true,"购买门票",null);}
    private List<Map<String,Object>> rows(long id){return db.list("SELECT * FROM ticket_home WHERE tenant_id=? AND channel_id=?",db.tenant(),id);}
    private String encode(Config config){try{return json.writeValueAsString(config);}catch(Exception e){throw new IllegalStateException("首页设置保存失败",e);}}
    private Config decode(Object value){try{return json.readValue(value.toString(),Config.class);}catch(Exception e){throw new IllegalStateException("首页设置读取失败",e);}}
    public Config published(Map<String,Object> channel){var list=rows(number(channel,"id"));return list.isEmpty()?fallback(channel):decode(list.get(0).get("publishedJson"));}
    public Map<String,Object> get(long id){var channel=channel(id,false);var list=rows(id);if(list.isEmpty())return Map.of("draft",fallback(channel),"published",fallback(channel),"revision",0L,"publishedVersion",0L,"hasDraftChanges",false);
        var row=list.get(0);var draft=decode(row.get("draftJson"));var published=decode(row.get("publishedJson"));return Map.of("draft",draft,"published",published,"revision",row.get("revision"),"publishedVersion",row.get("publishedVersion"),"hasDraftChanges",!draft.equals(published));}
    private void validateTarget(long channelId,Config config){if(config.targetProductId()!=null)db.one("SELECT id FROM ticket_product WHERE tenant_id=? AND channel_id=? AND id=? AND enabled=true",db.tenant(),channelId,config.targetProductId());}
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> save(Save req){var channel=channel(req.channelId(),true);validateTarget(req.channelId(),req.config());var list=rows(req.channelId());
        long revision=list.isEmpty()?0:number(list.get(0),"revision");require(revision==req.revision(),"首页设置已更新，请重新加载后再保存");
        if(list.isEmpty())db.update("INSERT INTO ticket_home(tenant_id,channel_id,draft_json,published_json,revision,published_version) VALUES(?,?,?,?,1,0)",db.tenant(),req.channelId(),encode(req.config()),encode(fallback(channel)));
        else db.update("UPDATE ticket_home SET draft_json=?,revision=revision+1 WHERE tenant_id=? AND channel_id=?",encode(req.config()),db.tenant(),req.channelId());return get(req.channelId());}
    @Transactional(rollbackFor=Exception.class)
    public Map<String,Object> publish(Publish req){channel(req.channelId(),true);var list=rows(req.channelId());require(!list.isEmpty(),"请先保存首页草稿");var row=list.get(0);require(number(row,"revision")==req.revision(),"首页设置已更新，请重新加载后发布");validateTarget(req.channelId(),decode(row.get("draftJson")));
        db.update("UPDATE ticket_home SET published_json=draft_json,published_version=published_version+1,revision=revision+1 WHERE tenant_id=? AND channel_id=?",db.tenant(),req.channelId());return get(req.channelId());}
}
