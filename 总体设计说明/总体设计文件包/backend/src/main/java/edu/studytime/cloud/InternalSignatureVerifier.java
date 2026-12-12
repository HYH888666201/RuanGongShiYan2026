package edu.studytime.cloud;

import edu.studytime.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

/**
 * 内部服务身份校验：HMAC-SHA256(服务标识 + 方法 + 路径 + 时间戳 + nonce + 正文 SHA256)。
 *
 * <p>与浏览器登录完全独立：不读会话，只认服务签名；允许时间偏差 300 秒；
 * nonce 以 (service_id, nonce) 唯一并保留至少 10 分钟。密钥只从环境变量注入。</p>
 */
@Component
public class InternalSignatureVerifier {

    public static final String HEADER_SERVICE = "X-Cloud-Service";
    public static final String HEADER_TIMESTAMP = "X-Cloud-Timestamp";
    public static final String HEADER_NONCE = "X-Cloud-Nonce";
    public static final String HEADER_SIGNATURE = "X-Cloud-Signature";

    private static final Logger log = LoggerFactory.getLogger(InternalSignatureVerifier.class);

    private final CloudProperties properties;
    private final NonceMapper nonceMapper;

    public InternalSignatureVerifier(CloudProperties properties, NonceMapper nonceMapper) {
        this.properties = properties;
        this.nonceMapper = nonceMapper;
    }

    /** 校验失败抛 401；nonce 重放抛 401 REPLAY_DETECTED；密钥未配置抛 500。 */
    public void verify(HttpServletRequest request, byte[] body) {
        String serviceId = request.getHeader(HEADER_SERVICE);
        String timestampText = request.getHeader(HEADER_TIMESTAMP);
        String nonce = request.getHeader(HEADER_NONCE);
        String signature = request.getHeader(HEADER_SIGNATURE);
        if (isBlank(serviceId) || isBlank(timestampText) || isBlank(nonce) || isBlank(signature)) {
            throw unauthorized("缺少服务签名请求头");
        }
        if (!serviceId.equals(properties.getInternalServiceId()) || nonce.length()>64) {
            throw unauthorized("服务标识或nonce不合法");
        }
        long timestamp;
        try {
            timestamp = Long.parseLong(timestampText.trim());
        } catch (NumberFormatException e) {
            throw unauthorized("时间戳格式错误");
        }
        long now = Instant.now().getEpochSecond();
        if (Math.abs(now - timestamp) > properties.getClockSkewSeconds()) {
            throw unauthorized("时间戳超出允许范围");
        }
        String secret = properties.getInternalSharedSecret();
        if (isBlank(secret)) {
            throw new ApiException(500, "INTERNAL_ERROR", "内部接口未配置共享密钥");
        }
        String expected = sign(secret, request.getMethod(), request.getRequestURI(), timestamp, nonce, body);
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                signature.trim().getBytes(StandardCharsets.UTF_8))) {
            throw unauthorized("签名错误");
        }
        try {
            nonceMapper.insert(serviceId, nonce, Instant.now());
        } catch (DuplicateKeyException e) {
            throw new ApiException(401, CloudErrorCodes.REPLAY_DETECTED, "请求已处理，请勿重放");
        }
        cleanupExpiredNonces();
    }

    public String sign(String secret, String method, String path, long timestamp, String nonce, byte[] body) {
        String canonical = method + "\n" + path + "\n" + timestamp + "\n" + nonce + "\n" + sha256Hex(body);
        return hmacSha256Hex(secret, canonical);
    }

    private void cleanupExpiredNonces() {
        try {
            Instant cutoff = Instant.now().minus(Math.max(10, properties.getNonceRetentionMinutes()), ChronoUnit.MINUTES);
            nonceMapper.deleteOlderThan(cutoff);
        } catch (RuntimeException e) {
            // 清理失败不影响本次校验；保留日志便于排查。
            log.warn("清理过期 nonce 失败：{}", e.getMessage());
        }
    }

    public static String sha256Hex(byte[] input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(input == null ? new byte[0] : input));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    public static String hmacSha256Hex(String secret, String message) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(message.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 不可用", e);
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static ApiException unauthorized(String message) {
        return new ApiException(401, CloudErrorCodes.INVALID_SERVICE_SIGNATURE, message);
    }
}
