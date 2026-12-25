package org.vnwildlife.backend.auth.service;

import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;

import javax.crypto.spec.SecretKeySpec;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

@Service
public class JwtTokenService {
    // Tên claim chứa phiên bản token của tài khoản
    private static final String VERSION_CLAIM = "ver";
    private final JwtEncoder encoder;
    private final NimbusJwtDecoder decoder;
    private final String issuer;
    private final String audience;
    private final Duration accessTokenTtl;

    public JwtTokenService(@Value("${app.jwt.secret-base64:}") String secretBase64,
                           @Value("${app.jwt.issuer:vn-wildlife-ai}") String issuer,
                           @Value("${app.jwt.audience:vn-wildlife-flutter}") String audience,
                           // PT15M = 15 phút
                           @Value("${app.jwt.access-token-ttl:PT15M}") Duration accessTokenTtl) {
        if (issuer == null || issuer.isBlank() || audience == null || audience.isBlank()) {
            throw new IllegalArgumentException("JWT issuer and audience must not be blank");
        }
        if (accessTokenTtl == null || accessTokenTtl.toSeconds() < 1
                || accessTokenTtl.compareTo(Duration.ofHours(24)) > 0) {
            throw new IllegalArgumentException("JWT access token lifetime must be between 1 second and 24 hours");
        }
        this.issuer = issuer;
        this.audience = audience;
        this.accessTokenTtl = accessTokenTtl;
        var key = new SecretKeySpec(signingKey(secretBase64), "HmacSHA256");
        // Thư viện xử lý chữ ký JWT
        encoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
        decoder = NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(Duration.ZERO), new JwtIssuerValidator(issuer), token -> {
                    // Bắt buộc token có thời hạn, thời điểm cấp và đúng ứng dụng nhận token.
                    boolean valid = token.getExpiresAt() != null && token.getIssuedAt() != null
                            && token.getExpiresAt().isAfter(token.getIssuedAt())
                            && !token.getIssuedAt().isAfter(Instant.now())
                            && token.getAudience() != null && token.getAudience().contains(audience);
                    return valid ? OAuth2TokenValidatorResult.success()
                            : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token"));
                }));
    }

    public record IssuedToken(String value, Instant expiresAt, long expiresIn) {}

    // tokenVersion lấy từ User lúc đăng nhập, được ký chung nên app không sửa được.
    public IssuedToken issue(UUID userId, int tokenVersion) {
        Instant issuedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Instant expiresAt = issuedAt.plus(accessTokenTtl);
        var claims = JwtClaimsSet.builder().issuer(issuer).audience(List.of(audience))
                .subject(userId.toString()).issuedAt(issuedAt).expiresAt(expiresAt)
                .id(UUID.randomUUID().toString()).claim(VERSION_CLAIM, tokenVersion).build();
        var header = JwsHeader.with(MacAlgorithm.HS256).type("JWT").build();
        String value = encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new IssuedToken(value, expiresAt, accessTokenTtl.toSeconds());
    }

    public UUID verifyAndGetUserId(String token) {
        String subject = decoder.decode(token).getSubject();
        if (subject == null) throw new JwtException("JWT subject is required");
        UUID userId;
        try {
            userId = UUID.fromString(subject);
        } catch (IllegalArgumentException exception) {
            throw new JwtException("JWT subject must be a UUID", exception);
        }
        if (!userId.toString().equals(subject)) throw new JwtException("JWT subject must be a canonical UUID");
        return userId;
    }

    // Token có còn đúng phiên bản hiện tại của tài khoản không (REQ-25)?
    // false khi tài khoản đã bị khóa sau lúc cấp token, hoặc token kiểu cũ không có claim này.
    public boolean matchesVersion(String token, int currentVersion) {
        try {
            return decoder.decode(token).getClaim(VERSION_CLAIM) instanceof Number version
                    && version.longValue() == currentVersion;
        } catch (JwtException exception) {
            return false; // ví dụ token vừa hết hạn đúng lúc này
        }
    }

    private byte[] signingKey(String secretBase64) {
        if (secretBase64 == null || secretBase64.isBlank()) {
            byte[] generated = new byte[32];
            new SecureRandom().nextBytes(generated);
            LoggerFactory.getLogger(getClass()).warn(
                    "Chưa đặt JWT_SECRET");
            return generated;
        }
        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(secretBase64.strip());
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("JWT secret must use standard Base64 encoding");
        }
        if (decoded.length < 32) throw new IllegalArgumentException("JWT secret must contain at least 32 decoded bytes");
        return decoded;
    }
}
