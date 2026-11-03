package com.example.cookiebrowser.core;

import android.util.Base64;
import android.util.Log;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.spec.MGF1ParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.OAEPParameterSpec;
import javax.crypto.spec.PSource;
import javax.crypto.spec.SecretKeySpec;

/**
 * 商业级跨端数据信封加解密引擎 (支持 desktop-launch-v1 与 RSA-OAEP-SHA256 + AES-256-GCM)
 */
public class CryptoEngine {

    private static final String TAG = "CryptoEngine";
    public static final String PROTOCOL_FORMAT = "desktop-launch-v1";
    private static final int RSA_KEY_SIZE = 2048;
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_LENGTH = 128; // bits
    private static final int AES_KEY_SIZE = 32;

    private static final CryptoEngine INSTANCE = new CryptoEngine();

    public static CryptoEngine getInstance() {
        return INSTANCE;
    }

    public static class PendingLaunch {
        public final String requestId;
        public final String scope;
        public final String resourceId;
        public final String nonce;
        public final String publicKeyPem;
        public final PrivateKey privateKey;
        public final long expiresAt;
        public volatile boolean consumed = false;

        public PendingLaunch(String requestId, String scope, String resourceId, String nonce,
                             String publicKeyPem, PrivateKey privateKey, long expiresAt) {
            this.requestId = requestId;
            this.scope = scope;
            this.resourceId = resourceId;
            this.nonce = nonce;
            this.publicKeyPem = publicKeyPem;
            this.privateKey = privateKey;
            this.expiresAt = expiresAt;
        }
    }

    private final Map<String, PendingLaunch> pendingLaunches = new ConcurrentHashMap<>();
    private final SecureRandom secureRandom = new SecureRandom();

    private CryptoEngine() {}

    /**
     * 生成一次性启动准备凭据 (60秒有效，本地内存隔离)
     */
    public PendingLaunch prepareLaunch(String scope, String resourceId) throws Exception {
        cleanExpiredLaunches();

        if (scope == null || scope.isEmpty() || scope.length() > 256) {
            throw new IllegalArgumentException("请提供有效的应用资源范围 (scope)");
        }
        if (resourceId == null || resourceId.isEmpty() || resourceId.length() > 128) {
            throw new IllegalArgumentException("请提供有效的资源标识 (resourceId)");
        }
        if (pendingLaunches.size() >= 64) {
            throw new IllegalStateException("待处理启动请求过多，请稍后重试");
        }

        // 1. 生成临时 RSA-2048 密钥对
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("RSA");
        kpg.initialize(RSA_KEY_SIZE);
        KeyPair kp = kpg.generateKeyPair();

        // 2. 导出标准 SPKI PEM 格式公钥
        String pubBase64 = Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP);
        StringBuilder pem = new StringBuilder();
        pem.append("-----BEGIN PUBLIC KEY-----\n");
        for (int i = 0; i < pubBase64.length(); i += 64) {
            pem.append(pubBase64, i, Math.min(i + 64, pubBase64.length())).append("\n");
        }
        pem.append("-----END PUBLIC KEY-----\n");
        String publicKeyPem = pem.toString();

        // 3. 生成 32 字节随机 Nonce (64 字符十六进制)
        byte[] nonceBytes = new byte[32];
        secureRandom.nextBytes(nonceBytes);
        StringBuilder nonceHex = new StringBuilder();
        for (byte b : nonceBytes) {
            nonceHex.append(String.format("%02x", b));
        }
        String nonce = nonceHex.toString();

        String requestId = UUID.randomUUID().toString();
        long expiresAt = System.currentTimeMillis() + 60000;

        PendingLaunch launch = new PendingLaunch(requestId, scope, resourceId, nonce, publicKeyPem, kp.getPrivate(), expiresAt);
        pendingLaunches.put(requestId, launch);
        return launch;
    }

    /**
     * 校验并解密来自 SaaS 服务端的 desktop-launch-v1 启动信封
     */
    public JSONObject decryptLaunchEnvelope(String requestId, JSONObject envelope) throws Exception {
        PendingLaunch pending = pendingLaunches.remove(requestId);
        if (pending == null) {
            throw new IllegalStateException("启动请求不存在或已失效");
        }
        if (pending.consumed) {
            throw new IllegalStateException("启动配置已被使用，请重新获取");
        }
        pending.consumed = true;

        if (System.currentTimeMillis() > pending.expiresAt) {
            throw new IllegalStateException("启动请求已过期，请重新发起");
        }

        String format = envelope.optString("format");
        String scope = envelope.optString("scope");
        String resourceId = envelope.optString("resourceId");
        String nonce = envelope.optString("nonce");
        long expiresAt = envelope.optLong("expiresAt", 0);

        if (!PROTOCOL_FORMAT.equals(format)) {
            throw new IllegalArgumentException("启动协议版本不匹配: " + format);
        }
        if (!pending.scope.equals(scope) || !pending.resourceId.equals(resourceId) || !pending.nonce.equals(nonce)) {
            throw new IllegalArgumentException("启动配置信封与请求参数不一致");
        }
        long now = System.currentTimeMillis();
        if (expiresAt < now - 5000 || expiresAt > now + 65000) {
            throw new IllegalArgumentException("启动配置有效期校验失败");
        }

        String wrappedKeyB64 = envelope.optString("wrappedKey");
        String ivB64 = envelope.optString("iv");
        String tagB64 = envelope.optString("tag");
        String ciphertextB64 = envelope.optString("ciphertext");

        byte[] wrappedKeyBytes = Base64.decode(wrappedKeyB64, Base64.DEFAULT);
        byte[] ivBytes = Base64.decode(ivB64, Base64.DEFAULT);
        byte[] tagBytes = Base64.decode(tagB64, Base64.DEFAULT);
        byte[] cipherBytes = Base64.decode(ciphertextB64, Base64.DEFAULT);

        if (ivBytes.length != GCM_IV_LENGTH || tagBytes.length != 16) {
            throw new IllegalArgumentException("加密信封参数长度异常");
        }

        // 1. 私钥解开 AES-256 对称密钥 (RSA-OAEP-SHA256)
        Cipher rsaCipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        OAEPParameterSpec oaepParams = new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
        rsaCipher.init(Cipher.DECRYPT_MODE, pending.privateKey, oaepParams);
        byte[] aesKey = rsaCipher.doFinal(wrappedKeyBytes);

        if (aesKey.length != AES_KEY_SIZE) {
            throw new IllegalStateException("对称密钥长度异常: " + aesKey.length);
        }

        // 2. 解密载荷 (AES-256-GCM 与 AAD 校验)
        // 构造与 Node.js JSON.stringify 一致的 AAD 字符串
        String aadString = "{\"format\":\"" + format + "\",\"scope\":\"" + scope + "\",\"resourceId\":\"" + resourceId + "\",\"nonce\":\"" + nonce + "\",\"expiresAt\":" + expiresAt + "}";
        byte[] aadBytes = aadString.getBytes(StandardCharsets.UTF_8);

        Cipher gcmCipher = Cipher.getInstance("AES/GCM/NoPadding");
        GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_LENGTH, ivBytes);
        gcmCipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(aesKey, "AES"), gcmSpec);
        gcmCipher.updateAAD(aadBytes);

        // Java GCM 解密要求将 Tag 拼接于 Ciphertext 尾部
        byte[] combined = new byte[cipherBytes.length + tagBytes.length];
        System.arraycopy(cipherBytes, 0, combined, 0, cipherBytes.length);
        System.arraycopy(tagBytes, 0, combined, cipherBytes.length, tagBytes.length);

        byte[] decryptedBytes = gcmCipher.doFinal(combined);
        String profileJsonStr = new String(decryptedBytes, StandardCharsets.UTF_8);
        JSONObject profile = new JSONObject(profileJsonStr);

        // 校验 profile id 是否匹配 resourceId
        String idInProfile = profile.optString("id");
        if (!pending.resourceId.equals(idInProfile) && !resourceId.equals(idInProfile)) {
            Log.w(TAG, "Profile ID mismatch, resourceId: " + resourceId + ", profile.id: " + idInProfile);
        }

        return profile;
    }

    /**
     * 将会话快照 (Cookie 与 LocalStorage) 打包为 RSA-OAEP-SHA256 + AES-256-GCM 加密信封
     */
    public JSONObject encryptSessionSnapshot(String operationId, String publicKeyPem, JSONObject snapshot) throws Exception {
        if (operationId == null || operationId.isEmpty()) {
            throw new IllegalArgumentException("operationId 不能为空");
        }
        if (publicKeyPem == null || publicKeyPem.isEmpty()) {
            throw new IllegalArgumentException("publicKeyPem 不能为空");
        }

        // 1. 解析目标公钥
        String cleanPem = publicKeyPem
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\\s+", "");
        byte[] keyBytes = Base64.decode(cleanPem, Base64.DEFAULT);
        X509EncodedKeySpec spec = new X509EncodedKeySpec(keyBytes);
        KeyFactory kf = KeyFactory.getInstance("RSA");
        PublicKey publicKey = kf.generatePublic(spec);

        // 2. 生成随机 AES-256 密钥与 IV
        byte[] aesKey = new byte[AES_KEY_SIZE];
        byte[] iv = new byte[GCM_IV_LENGTH];
        secureRandom.nextBytes(aesKey);
        secureRandom.nextBytes(iv);

        // 3. 对载荷执行 AES-256-GCM 加密
        byte[] payloadBytes = snapshot.toString().getBytes(StandardCharsets.UTF_8);
        byte[] aadBytes = operationId.getBytes(StandardCharsets.UTF_8);

        Cipher gcmCipher = Cipher.getInstance("AES/GCM/NoPadding");
        GCMParameterSpec gcmSpec = new GCMParameterSpec(GCM_TAG_LENGTH, iv);
        gcmCipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(aesKey, "AES"), gcmSpec);
        gcmCipher.updateAAD(aadBytes);

        byte[] cipherAndTag = gcmCipher.doFinal(payloadBytes);
        int cipherLen = cipherAndTag.length - 16;
        byte[] cipherBytes = Arrays.copyOfRange(cipherAndTag, 0, cipherLen);
        byte[] tagBytes = Arrays.copyOfRange(cipherAndTag, cipherLen, cipherAndTag.length);

        // 4. RSA-OAEP-SHA256 加密对称密钥
        Cipher rsaCipher = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding");
        OAEPParameterSpec oaepParams = new OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA256, PSource.PSpecified.DEFAULT);
        rsaCipher.init(Cipher.ENCRYPT_MODE, publicKey, oaepParams);
        byte[] wrappedKeyBytes = rsaCipher.doFinal(aesKey);

        JSONObject envelope = new JSONObject();
        envelope.put("wrappedKey", Base64.encodeToString(wrappedKeyBytes, Base64.NO_WRAP));
        envelope.put("iv", Base64.encodeToString(iv, Base64.NO_WRAP));
        envelope.put("ciphertext", Base64.encodeToString(cipherBytes, Base64.NO_WRAP));
        envelope.put("tag", Base64.encodeToString(tagBytes, Base64.NO_WRAP));
        return envelope;
    }

    private void cleanExpiredLaunches() {
        long now = System.currentTimeMillis();
        for (Map.Entry<String, PendingLaunch> entry : pendingLaunches.entrySet()) {
            if (entry.getValue().expiresAt < now || entry.getValue().consumed) {
                pendingLaunches.remove(entry.getKey());
            }
        }
    }
}
