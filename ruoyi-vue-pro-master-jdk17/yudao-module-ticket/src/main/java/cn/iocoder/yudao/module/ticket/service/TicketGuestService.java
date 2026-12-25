package cn.iocoder.yudao.module.ticket.service;
import cn.hutool.core.util.IdcardUtil;
import cn.iocoder.yudao.framework.common.util.json.JsonUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.SecureRandom;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;
/** Full visitor data never appears in ordinary list/get endpoints or application logs. */
@Service
public class TicketGuestService {
    private final TicketStore db;
    @Value("${qgq.ticket.guest-key-file:${user.dir}/.local/ticket-guest.key}") private String keyFile;
    public TicketGuestService(TicketStore db){this.db=db;}
    public static TicketRequests.Guest validate(TicketRequests.Guest g){
        require(g!=null,"请填写游客姓名、手机号和身份证号");
        String name=Objects.toString(g.name(),"").trim(),mobile=Objects.toString(g.mobile(),"").trim(),card=Objects.toString(g.idCard(),"").trim().toUpperCase(Locale.ROOT);
        require(name.matches("[\\p{L}·• .'-]{2,50}"),"请填写正确的游客姓名（2至50字）");
        require(mobile.matches("1[3-9][0-9]{9}"),"请填写正确的11位手机号");
        require(card.matches("[0-9]{17}[0-9X]") && IdcardUtil.isValidCard18(card),"请填写正确的18位身份证号");
        return new TicketRequests.Guest(name,mobile,card);
    }
    public void prepare(){key(true);}
    private String context(String order){return "guest:v1:"+db.tenant()+":"+order;}
    public void save(String order,TicketRequests.Guest input){
        var g=validate(input);String cipher=TicketWechatCredentialService.encrypt(JsonUtils.toJsonString(g),key(true),context(order));
        db.update("UPDATE ticket_order SET guest_cipher=?,guest_name_masked=?,guest_mobile_masked=?,guest_id_masked=? WHERE tenant_id=? AND id=?",cipher,new String(Character.toChars(g.name().codePointAt(0)))+"*",g.mobile().substring(0,3)+"****"+g.mobile().substring(7),g.idCard().substring(0,3)+"***********"+g.idCard().substring(14),db.tenant(),order);
    }
    private TicketRequests.Guest read(String order){
        var row=db.one("SELECT guest_cipher FROM ticket_order WHERE tenant_id=? AND id=?",db.tenant(),order);
        require(!string(row,"guestCipher").isBlank(),"该历史订单未登记完整游客信息");
        return decode(order,string(row,"guestCipher"),key(false));
    }
    private TicketRequests.Guest decode(String order,String cipher,byte[] secret){
        try{return JsonUtils.parseObject(TicketWechatCredentialService.decrypt(cipher,secret,context(order)),TicketRequests.Guest.class);}
        catch(Exception e){throw new IllegalStateException("游客信息读取失败，请检查服务器游客加密密钥");}
    }
    public boolean matches(String order,TicketRequests.Guest input){return read(order).equals(validate(input));}
    @Transactional(rollbackFor=Exception.class)
    public TicketRequests.Guest reveal(String order,long operator,String purpose){
        require(purpose!=null&&!purpose.trim().isEmpty()&&purpose.length()<=100,"请填写查看游客信息的业务用途（最多100字）");
        var result=read(order);
        db.update("INSERT INTO ticket_guest_access_log(tenant_id,order_id,operator_id,purpose) VALUES(?,?,?,?)",db.tenant(),order,operator,purpose.trim());return result;
    }
    /** Read at most one visible page. Each returned record has its own audit entry. */
    @Transactional(rollbackFor=Exception.class)
    public Map<String,TicketRequests.Guest> revealPage(List<String> ids,long operator,String purpose) {
        require(ids!=null && !ids.isEmpty() && ids.size()<=20,"一次最多核对20笔订单");
        require(ids.stream().allMatch(id -> id!=null && !id.isBlank() && id.length()<=40),"订单号不正确");
        require(purpose!=null && !purpose.isBlank() && purpose.length()<=100,"请填写查看游客信息的业务用途（最多100字）");
        long tenant=db.tenant();
        List<Object> args=new ArrayList<>();
        args.add(tenant);
        args.addAll(ids);
        String slots=String.join(",",Collections.nCopies(ids.size(),"?"));
        var rows=db.list("SELECT id,guest_cipher FROM ticket_order WHERE tenant_id=? AND guest_cipher<>'' AND id IN ("+slots+")",args.toArray());
        Map<String,TicketRequests.Guest> results=new LinkedHashMap<>();
        if (rows.isEmpty()) return results;
        byte[] secret=key(false);
        List<Object> logArgs=new ArrayList<>();
        for (var row:rows) {
            String id=string(row,"id");
            try {
                results.put(id,decode(id,string(row,"guestCipher"),secret));
            } catch (IllegalStateException unreadable) {
                // Keep the other orders available. A missing entry is retried individually by the UI.
                continue;
            }
            Collections.addAll(logArgs,tenant,id,operator,purpose.trim());
        }
        if (!results.isEmpty()) {
            String values=String.join(",",Collections.nCopies(results.size(),"(?,?,?,?)"));
            int written=db.update("INSERT INTO ticket_guest_access_log(tenant_id,order_id,operator_id,purpose) VALUES "+values,logArgs.toArray());
            require(written==results.size(),"游客信息访问记录写入失败");
        }
        return results;
    }
    private synchronized byte[] key(boolean create){
        try{
            Path path=Path.of(keyFile).toAbsolutePath();
            if(!Files.exists(path)){
                require(create && db.list("SELECT id FROM ticket_order WHERE tenant_id=? AND guest_cipher<>'' LIMIT 1",db.tenant()).isEmpty(),"游客加密密钥缺失，请恢复原密钥");
                Files.createDirectories(path.getParent());
                try {Files.createFile(path);var acl=Files.getFileAttributeView(path,AclFileAttributeView.class);
                    if(acl!=null)acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(Files.getOwner(path)).setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
                    else Files.setPosixFilePermissions(path,PosixFilePermissions.fromString("rw-------"));
                    byte[] bytes=new byte[32];new SecureRandom().nextBytes(bytes);Files.write(path,bytes);
                }catch(FileAlreadyExistsException ignored){}
            }
            byte[] bytes=Files.readAllBytes(path);require(bytes.length==32,"游客加密密钥格式不正确");return bytes;
        }catch(Exception e){throw new IllegalStateException("游客加密密钥不可用，请检查服务器密钥文件与权限");}
    }
}
