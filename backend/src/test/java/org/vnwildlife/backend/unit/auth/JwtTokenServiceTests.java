package org.vnwildlife.backend.unit.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jwt.JwtException;
import org.vnwildlife.backend.auth.service.JwtTokenService;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

// Chỉ dùng khóa thử cố định; không đọc khóa môi trường hay kết nối database của ứng dụng.
class JwtTokenServiceTests {
    private static final byte[] KEY = "jwt-test-signing-key-at-least-32-bytes-long-1234567890-abcdefghijklmno"
            .getBytes(StandardCharsets.UTF_8);
    private static final String SECRET = Base64.getEncoder().encodeToString(KEY);
    private final JwtTokenService tokens = new JwtTokenService(SECRET, "test-issuer", "test-mobile", Duration.ofMinutes(15));

    @Test
    void issuesSignedTokenWithExpectedLifetimeAndStableSubject() throws Exception {
        UUID id = UUID.randomUUID();
        var issued = tokens.issue(id, 0);
        var jwt = SignedJWT.parse(issued.value());
        assertEquals(id, tokens.verifyAndGetUserId(issued.value()));
        assertEquals(JWSAlgorithm.HS256, jwt.getHeader().getAlgorithm());
        assertEquals(900, issued.expiresIn());
        assertEquals(issued.expiresAt(), jwt.getJWTClaimsSet().getExpirationTime().toInstant());
        assertEquals(900, Duration.between(jwt.getJWTClaimsSet().getIssueTime().toInstant(), issued.expiresAt()).toSeconds());
        assertFalse(jwt.getJWTClaimsSet().getClaims().containsKey("password"));
        assertFalse(jwt.getJWTClaimsSet().getClaims().containsKey("passwordHash"));
        assertFalse(jwt.getJWTClaimsSet().getClaims().containsKey("role"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"expired", "issuer", "audience", "missingExpiry", "missingIssuedAt", "futureIssuedAt",
            "futureNotBefore", "missingSubject", "invalidSubject", "wrongKey", "wrongAlgorithm", "unsigned"})
    void rejectsInvalidSignedClaimsAndAlgorithms(String scenario) throws Exception {
        // Tạo token lỗi ngay trong test thay vì chờ token hết hạn bằng Thread.sleep.
        Instant now = Instant.now();
        var claims = new JWTClaimsSet.Builder().issuer("test-issuer").audience("test-mobile")
                .subject(UUID.randomUUID().toString()).issueTime(Date.from(now.minusSeconds(10)))
                .expirationTime(Date.from(now.plusSeconds(300)));
        switch (scenario) {
            case "expired" -> claims.expirationTime(Date.from(now.minusSeconds(2)));
            case "issuer" -> claims.issuer("another-issuer");
            case "audience" -> claims.audience("another-app");
            case "missingExpiry" -> claims.expirationTime(null);
            case "missingIssuedAt" -> claims.issueTime(null);
            case "futureIssuedAt" -> claims.issueTime(Date.from(now.plusSeconds(120)));
            case "futureNotBefore" -> claims.notBeforeTime(Date.from(now.plusSeconds(120)));
            case "missingSubject" -> claims.subject(null);
            case "invalidSubject" -> claims.subject("not-a-uuid");
            default -> { }
        }
        if (scenario.equals("unsigned")) {
            String unsigned = new com.nimbusds.jwt.PlainJWT(claims.build()).serialize();
            assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId(unsigned));
            return;
        }
        var jwt = new SignedJWT(new JWSHeader(scenario.equals("wrongAlgorithm") ? JWSAlgorithm.HS512 : JWSAlgorithm.HS256), claims.build());
        byte[] signingKey = scenario.equals("wrongKey") ? new byte[64] : KEY;
        jwt.sign(new MACSigner(signingKey));
        // Subject không phải UUID cũng phải được báo là lỗi JWT sau khi xác minh chữ ký.
        assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId(jwt.serialize()));
    }

    @Test
    void matchesOnlyTheVersionSignedIntoTheToken() throws Exception {
        String token = tokens.issue(UUID.randomUUID(), 3).value();
        assertTrue(tokens.matchesVersion(token, 3));
        assertFalse(tokens.matchesVersion(token, 4));
        assertFalse(tokens.matchesVersion("not-a-jwt", 3));
        // Token kiểu cũ: chữ ký đúng nhưng không có claim phiên bản.
        Instant now = Instant.now();
        var legacy = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), new JWTClaimsSet.Builder().issuer("test-issuer")
                .audience("test-mobile").subject(UUID.randomUUID().toString()).issueTime(Date.from(now.minusSeconds(10)))
                .expirationTime(Date.from(now.plusSeconds(300))).build());
        legacy.sign(new MACSigner(KEY));
        assertFalse(tokens.matchesVersion(legacy.serialize(), 0));
    }

    @Test
    void rejectsTamperingAndInvalidConfiguration() {
        String token = tokens.issue(UUID.randomUUID(), 0).value();
        String[] parts = token.split("\\.");
        parts[1] = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"sub\":\"forged\"}".getBytes(StandardCharsets.UTF_8));
        assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId(String.join(".", parts)));
        assertThrows(IllegalArgumentException.class, () -> new JwtTokenService("not base64!", "issuer", "app", Duration.ofMinutes(15)));
        assertThrows(IllegalArgumentException.class, () -> new JwtTokenService("YWJj", "issuer", "app", Duration.ofMinutes(15)));
        assertThrows(IllegalArgumentException.class, () -> new JwtTokenService(SECRET, "", "app", Duration.ofMinutes(15)));
        assertThrows(IllegalArgumentException.class, () -> new JwtTokenService(SECRET, "issuer", " ", Duration.ofMinutes(15)));
        assertThrows(IllegalArgumentException.class, () -> new JwtTokenService(SECRET, "issuer", "app", Duration.ZERO));
        assertThrows(IllegalArgumentException.class, () -> new JwtTokenService(SECRET, "issuer", "app", Duration.ofHours(25)));
    }

    @Test
    void temporaryKeysAreDifferentAfterRestartButConfiguredKeysRemainCompatible() {
        var first = new JwtTokenService("", "issuer", "app", Duration.ofMinutes(15));
        var restarted = new JwtTokenService("", "issuer", "app", Duration.ofMinutes(15));
        assertThrows(JwtException.class, () -> restarted.verifyAndGetUserId(first.issue(UUID.randomUUID(), 0).value()));
        UUID userId = UUID.randomUUID();
        var sameConfiguration = new JwtTokenService(SECRET, "test-issuer", "test-mobile", Duration.ofMinutes(15));
        assertEquals(userId, sameConfiguration.verifyAndGetUserId(tokens.issue(userId, 0).value()));
    }
}
