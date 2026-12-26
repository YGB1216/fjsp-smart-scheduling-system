package com.fjsp.security;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fjsp.common.BusinessException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Standard RFC 7519 HS256 JWT generator & verifier using JDK built-in HMAC-SHA256.
 */
@Service
public class JwtService {
    private static final Base64.Encoder B64_URL = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder B64_DEC = Base64.getUrlDecoder();

    private final ObjectMapper objectMapper;
    private final String secret;
    private final long expirationHours;

    public JwtService(
            ObjectMapper objectMapper,
            @Value("${app.jwt.secret}") String secret,
            @Value("${app.jwt.expiration-hours:24}") long expirationHours) {
        this.objectMapper = objectMapper;
        this.secret = secret;
        this.expirationHours = expirationHours;
    }

    public String generateToken(Long userId, String username, String realName, String role) {
        try {
            Map<String, Object> header = Map.of("alg", "HS256", "typ", "JWT");
            long now = Instant.now().getEpochSecond();
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("uid", userId);
            payload.put("sub", username);
            payload.put("name", realName);
            payload.put("role", role);
            payload.put("iat", now);
            payload.put("exp", now + expirationHours * 3600L);

            String h64 = B64_URL.encodeToString(objectMapper.writeValueAsBytes(header));
            String p64 = B64_URL.encodeToString(objectMapper.writeValueAsBytes(payload));
            String signingInput = h64 + "." + p64;
            String sig = B64_URL.encodeToString(hmacSha256(signingInput));
            return signingInput + "." + sig;
        } catch (Exception ex) {
            throw new BusinessException(500, "JWT签发失败: " + ex.getMessage());
        }
    }

    public UserContext.AuthUser parseToken(String token) {
        try {
            String[] parts = token.split("\\.");
            if (parts.length != 3) {
                throw new BusinessException(401, "无效的登录令牌格式");
            }
            String signingInput = parts[0] + "." + parts[1];
            byte[] expected = hmacSha256(signingInput);
            byte[] actual = B64_DEC.decode(parts[2]);
            if (!MessageDigest.isEqual(expected, actual)) {
                throw new BusinessException(401, "登录令牌签名校验失败");
            }

            byte[] payloadBytes = B64_DEC.decode(parts[1]);
            Map<String, Object> claims = objectMapper.readValue(payloadBytes, new TypeReference<>() {});
            long exp = ((Number) claims.get("exp")).longValue();
            if (Instant.now().getEpochSecond() > exp) {
                throw new BusinessException(401, "登录令牌已过期，请重新登录");
            }

            Long uid = ((Number) claims.get("uid")).longValue();
            String sub = String.valueOf(claims.get("sub"));
            String name = String.valueOf(claims.getOrDefault("name", sub));
            String role = String.valueOf(claims.get("role"));
            return new UserContext.AuthUser(uid, sub, name, role);
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(401, "登录令牌解析失败，请重新登录");
        }
    }

    private byte[] hmacSha256(String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return mac.doFinal(data.getBytes(StandardCharsets.UTF_8));
    }
}
