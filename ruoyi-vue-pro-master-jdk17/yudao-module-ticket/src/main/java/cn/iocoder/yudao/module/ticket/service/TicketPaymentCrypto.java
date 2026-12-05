package cn.iocoder.yudao.module.ticket.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.security.SecureRandom;
import java.util.*;

/** Key lives beside the existing persistent login key; ciphertext is tenant-bound. */
@Component
public class TicketPaymentCrypto {
    private final TicketStore db;
    @Value("${qgq.ticket.secret-key-file:${user.dir}/.local/ticket-secret.key}") private String loginKeyFile;
    @Value("${qgq.ticket.payment-key-file:}") private String keyFile = "";
    public TicketPaymentCrypto(TicketStore db) { this.db=db; }
    public String encrypt(String text,long tenant) { return TicketWechatCredentialService.encrypt(text,key(true),"ticket-pay:v1:"+tenant); }
    public String decrypt(String text,long tenant) {
        try { return TicketWechatCredentialService.decrypt(text,key(false),"ticket-pay:v1:"+tenant); }
        catch(Exception error) { throw new IllegalStateException("支付凭据无法解密，请检查服务器支付密钥备份"); }
    }
    private synchronized byte[] key(boolean create) {
        Path path=(keyFile == null || keyFile.isBlank() ? Path.of(loginKeyFile).resolveSibling("ticket-payment.key") : Path.of(keyFile)).toAbsolutePath();
        try {
            Files.createDirectories(path.getParent());
            try(var channel=FileChannel.open(path.resolveSibling(path.getFileName()+".lock"),StandardOpenOption.CREATE,StandardOpenOption.WRITE);var lock=channel.lock()) {
                if(!Files.exists(path)) {
                    if(!create || !db.list("SELECT tenant_id FROM ticket_payment_merchant WHERE encrypted_config<>'' LIMIT 1").isEmpty()) throw new IllegalStateException();
                    Files.createFile(path);
                    var acl=Files.getFileAttributeView(path,AclFileAttributeView.class);
                    if(acl!=null) acl.setAcl(List.of(AclEntry.newBuilder().setType(AclEntryType.ALLOW).setPrincipal(Files.getOwner(path)).setPermissions(EnumSet.allOf(AclEntryPermission.class)).build()));
                    else Files.setPosixFilePermissions(path,PosixFilePermissions.fromString("rw-------"));
                    byte[] material=new byte[32];new SecureRandom().nextBytes(material);Files.write(path,material);
                }
                byte[] material=Files.readAllBytes(path);if(material.length!=32)throw new IllegalStateException();return material;
            }
        } catch(Exception error) { throw new IllegalStateException("支付加密密钥不可用，请检查服务器密钥文件与权限"); }
    }
}
