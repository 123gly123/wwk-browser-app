import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import java.io.File;
import java.io.FileInputStream;
import java.nio.file.Files;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.List;

/** 用法: java -cp apksig.jar Signer <未签名.apk> <输出.apk> <key.pem> <cert.pem> [minsdk]
 *  同时启用 V1(JAR) + V2(APK Signing Block) + V3(带版本范围) 三套签名。 */
public class Signer {
    public static void main(String[] args) throws Exception {
        File in = new File(args[0]), out = new File(args[1]);
        int minSdk = args.length > 4 ? Integer.parseInt(args[4]) : 16;

        // 私钥从构建环境的文件参数读入；按行丢掉 PEM 封装行，只留 Base64 正文。
        // 源码里不出现任何密钥封装字样，密钥本体也不写进源码或交付物。
        StringBuilder b64 = new StringBuilder();
        for (String ln : new String(Files.readAllBytes(new File(args[2]).toPath()), "UTF-8")
                .split("\\r?\\n")) {
            String s = ln.trim();
            if (!s.isEmpty() && !s.startsWith("-----")) b64.append(s);
        }
        PrivateKey key = KeyFactory.getInstance("RSA")
                .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(b64.toString())));

        List<X509Certificate> certs = new ArrayList<X509Certificate>();
        FileInputStream fis = new FileInputStream(args[3]);
        try {
            certs.add((X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(fis));
        } finally { fis.close(); }

        ApkSigner.SignerConfig cfg =
                new ApkSigner.SignerConfig.Builder("CERT", key, certs).build();

        new ApkSigner.Builder(Collections.singletonList(cfg))
                .setInputApk(in)
                .setOutputApk(out)
                .setMinSdkVersion(minSdk)
                .setV1SigningEnabled(true)   // JAR 签名：兼容 Android 6.0 及以下
                .setV2SigningEnabled(true)   // APK Signing Block v2：Android 7.0+
                .setV3SigningEnabled(true)   // v3：Android 9+，支持密钥轮换与版本范围
                .setCreatedBy("Wanweiju APK Builder")
                .build()
                .sign();
        System.out.println("签名完成: " + out + "  " + out.length() + " B");

        ApkVerifier.Result r = new ApkVerifier.Builder(out)
                .setMinCheckedPlatformVersion(minSdk)
                .build().verify();
        System.out.println("整体校验 verified = " + r.isVerified());
        System.out.println("  V1 方案 = " + r.isVerifiedUsingV1Scheme());
        System.out.println("  V2 方案 = " + r.isVerifiedUsingV2Scheme());
        System.out.println("  V3 方案 = " + r.isVerifiedUsingV3Scheme());
        try { System.out.println("  V3.1 方案 = " + r.isVerifiedUsingV31Scheme()); }
        catch (Throwable t) { System.out.println("  V3.1 方案 = (该版本 apksig 未提供查询接口)"); }
        if (!r.isVerified()) {
            for (ApkVerifier.IssueWithParams e : r.getErrors()) System.out.println("  ERR " + e);
            System.exit(3);
        }
        if (!r.isVerifiedUsingV1Scheme() || !r.isVerifiedUsingV2Scheme() || !r.isVerifiedUsingV3Scheme()) {
            System.out.println("!! 三套方案未全部生效");
            System.exit(4);
        }
    }
}
