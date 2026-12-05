package cn.iocoder.yudao.module.ticket.service;

import java.io.StringReader;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.*;
import java.security.interfaces.RSAKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.*;
import org.bouncycastle.openssl.PEMParser;
import org.bouncycastle.openssl.PEMKeyPair;
import org.bouncycastle.openssl.jcajce.JcaPEMKeyConverter;
import org.bouncycastle.asn1.pkcs.PrivateKeyInfo;
import static cn.iocoder.yudao.module.ticket.service.TicketStore.require;

/** Local format/key-pair checks only. No gateway transaction or credential download. */
final class TicketPaymentMaterial {
    static X509Certificate certificate(String pem) {
        try {
            require(pem.length()<=32768 && pem.contains("-----BEGIN CERTIFICATE-----"),"请选择正确的商户API证书 apiclient_cert.pem");
            return (X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(pem.getBytes(StandardCharsets.US_ASCII)));
        } catch(Exception error) { throw new IllegalArgumentException("商户API证书格式不正确，请选择 apiclient_cert.pem"); }
    }
    static PrivateKey privateKey(String pem) {
        try(var parser=new PEMParser(new StringReader(pem))) {
            require(pem.length()<=32768,"商户私钥文件过大");
            Object value=parser.readObject();var converter=new JcaPEMKeyConverter();
            PrivateKey key=value instanceof PEMKeyPair pair ? converter.getKeyPair(pair).getPrivate()
                    : value instanceof PrivateKeyInfo info ? converter.getPrivateKey(info) : null;
            require(key instanceof RSAKey rsa && rsa.getModulus().bitLength()>=2048,"请选择RSA商户私钥 apiclient_key.pem");return key;
        } catch(Exception error) { throw new IllegalArgumentException("商户私钥格式不正确，请选择 apiclient_key.pem"); }
    }
    static PublicKey publicKey(String pem) {
        try {
            require(pem.length()<=32768 && pem.contains("-----BEGIN PUBLIC KEY-----"),"请选择微信支付公钥 pub_key.pem");
            String body=pem.replace("-----BEGIN PUBLIC KEY-----","").replace("-----END PUBLIC KEY-----","").replaceAll("\\s","");
            var key=KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(body)));
            require(key instanceof RSAKey rsa && rsa.getModulus().bitLength()>=2048,"微信支付公钥长度不足");return key;
        } catch(Exception error) { throw new IllegalArgumentException("微信支付公钥格式不正确，请选择 pub_key.pem"); }
    }
    static void match(X509Certificate certificate,PrivateKey privateKey) {
        try {
            var signature=Signature.getInstance("SHA256withRSA");byte[] challenge="ticket-payment-key-check".getBytes(StandardCharsets.US_ASCII);
            signature.initSign(privateKey);signature.update(challenge);byte[] signed=signature.sign();
            signature.initVerify(certificate.getPublicKey());signature.update(challenge);require(signature.verify(signed),"商户证书与私钥不匹配，请重新选择同一套文件");
        } catch(Exception error) { throw new IllegalArgumentException("商户证书与私钥不匹配，请重新选择同一套文件"); }
    }
    static String serial(X509Certificate certificate) { return certificate.getSerialNumber().toString(16).toUpperCase(Locale.ROOT); }
    private TicketPaymentMaterial() { }
}
