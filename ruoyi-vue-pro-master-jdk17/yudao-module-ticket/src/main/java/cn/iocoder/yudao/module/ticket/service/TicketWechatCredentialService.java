package cn.iocoder.yudao.module.ticket.service;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.*;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.*;

/** Credentials are encrypted with a server-local key, never returned by an API. */
@Service
public class TicketWechatCredentialService {
    private final TicketStore db;
    @Value("${qgq.ticket.secret-key-file:${user.dir}/.local/ticket-secret.key}") private String keyFile;
    public TicketWechatCredentialService(TicketStore db) { this.db=db; }
    @PostConstruct public void initialize() {
        db.update("CREATE TABLE IF NOT EXISTS ticket_wechat_credential (tenant_id BIGINT NOT NULL,channel_id BIGINT NOT NULL,encrypted_secret VARCHAR(512) NOT NULL,updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,PRIMARY KEY(tenant_id,channel_id))");
    }
    public Map<String,Object> status(long channelId) {
        var channel=db.one("SELECT * FROM ticket_channel WHERE tenant_id=? AND id=?",db.tenant(),channelId);
        boolean stored=!db.list("SELECT channel_id FROM ticket_wechat_credential WHERE tenant_id=? AND channel_id=?",db.tenant(),channelId).isEmpty();
        String env=System.getenv(string(channel,"secretEnv"));
        return Map.of("configured",stored || (env!=null&&!env.isBlank()),"source",stored?"BACKEND":env!=null&&!env.isBlank()?"ENV":"NONE");
    }
    @Transactional(rollbackFor=Exception.class)
    public void save(long channelId,String secret) {
        require(secret!=null&&secret.matches("[0-9a-fA-F]{32}"),"AppSecret 应为32位字母和数字，请从微信公众平台完整复制");
        var channel=db.one("SELECT * FROM ticket_channel WHERE tenant_id=? AND id=? FOR UPDATE",db.tenant(),channelId);
        String encrypted=encrypt(secret,key(true),context(channel));
        db.update("INSERT INTO ticket_wechat_credential(tenant_id,channel_id,encrypted_secret) VALUES(?,?,?) ON DUPLICATE KEY UPDATE encrypted_secret=VALUES(encrypted_secret),updated_at=CURRENT_TIMESTAMP",db.tenant(),channelId,encrypted);
    }
    public String resolve(Map<String,Object> channel) {
        var rows=db.list("SELECT encrypted_secret FROM ticket_wechat_credential WHERE tenant_id=? AND channel_id=?",db.tenant(),number(channel,"id"));
        if(rows.isEmpty()) return System.getenv(string(channel,"secretEnv"));
        return decrypt(string(rows.get(0),"encryptedSecret"),key(false),context(channel));
    }
    private String context(Map<String,Object> channel) { return db.tenant()+":"+number(channel,"id")+":"+string(channel,"appid"); }
    private synchronized byte[] key(boolean create) {
        Path path=Path.of(keyFile).toAbsolutePath();
        try {
            if(!Files.exists(path) && (!create || !db.list("SELECT channel_id FROM ticket_wechat_credential WHERE tenant_id=? LIMIT 1",db.tenant()).isEmpty())) throw new IllegalStateException();
            if(!Files.exists(path)) {
                Files.createDirectories(path.getParent());
                try {
                    Files.createFile(path);
                    var acl=Files.getFileAttributeView(path,AclFileAttributeView.class);
                    if(acl!=null) acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(Files.getOwner(path)).setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
                    else Files.setPosixFilePermissions(path,PosixFilePermissions.fromString("rw-------"));
                    byte[] bytes=new byte[32]; new SecureRandom().nextBytes(bytes); Files.write(path,bytes);
                } catch(FileAlreadyExistsException ignored) { }
            }
            byte[] bytes=Files.readAllBytes(path); if(bytes.length!=32) throw new IllegalStateException(); return bytes;
        } catch(Exception e) { throw new IllegalStateException("微信凭据加密密钥不可用，请检查服务器密钥文件与权限"); }
    }
    static String encrypt(String text,byte[] key,String context) {
        try {
            byte[] nonce=new byte[12]; new SecureRandom().nextBytes(nonce);
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,nonce)); cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            byte[] encrypted=cipher.doFinal(text.getBytes(StandardCharsets.UTF_8));
            byte[] result=new byte[nonce.length+encrypted.length]; System.arraycopy(nonce,0,result,0,nonce.length); System.arraycopy(encrypted,0,result,nonce.length,encrypted.length);
            return Base64.getEncoder().encodeToString(result);
        } catch(Exception e) { throw new IllegalStateException("微信凭据加密失败"); }
    }
    static String decrypt(String text,byte[] key,String context) {
        try {
            byte[] all=Base64.getDecoder().decode(text); Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(key,"AES"),new GCMParameterSpec(128,Arrays.copyOfRange(all,0,12))); cipher.updateAAD(context.getBytes(StandardCharsets.UTF_8));
            return new String(cipher.doFinal(Arrays.copyOfRange(all,12,all.length)),StandardCharsets.UTF_8);
        } catch(Exception e) { throw new IllegalStateException("微信凭据读取失败，请检查服务器密钥文件或重新配置"); }
    }
}
