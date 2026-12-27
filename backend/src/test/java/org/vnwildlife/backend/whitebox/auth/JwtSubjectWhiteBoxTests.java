package org.vnwildlife.backend.whitebox.auth;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.JwtException;
import org.vnwildlife.backend.auth.service.JwtTokenService;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class JwtSubjectWhiteBoxTests {
    private static final byte[] KEY = "white-box-test-key-at-least-32-bytes-24810126"
            .getBytes(StandardCharsets.UTF_8);
    private static final String SUBJECT = "abcdefab-1234-4abc-8def-abcdef123456";
    private final JwtTokenService tokens = new JwtTokenService(
            Base64.getEncoder().encodeToString(KEY), "white-box-issuer", "white-box-app", Duration.ofMinutes(15));

    @Test
    void path1_canonicalSubject_returnsUserId() throws Exception {
        // WB-A-08: token hợp lệ, subject đúng UUID dạng chuẩn, đi tới return.
        assertEquals(UUID.fromString(SUBJECT), tokens.verifyAndGetUserId(signedToken(SUBJECT)));
    }

    @Test
    void path2_missingSubject_throwsRequiredError() throws Exception {
        // WB-A-09: token vẫn có chữ ký và các claim khác hợp lệ, chỉ thiếu subject.
        String token = signedToken(null);
        JwtException error = assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId(token));
        assertEquals("JWT subject is required", error.getMessage());
    }

    @Test
    void path3_invalidUuid_throwsWithOriginalCause() throws Exception {
        // WB-A-10: UUID.fromString thất bại; kiểm tra cả lỗi JWT và nguyên nhân được giữ lại.
        String token = signedToken("not-a-uuid");
        JwtException error = assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId(token));
        assertEquals("JWT subject must be a UUID", error.getMessage());
        assertInstanceOf(IllegalArgumentException.class, error.getCause());
    }

    @Test
    void path4_uppercaseUuid_throwsCanonicalError() throws Exception {
        // WB-A-11: UUID đọc được nhưng dạng chữ hoa khác chuỗi chuẩn do toString trả về.
        String token = signedToken("ABCDEFAB-1234-4ABC-8DEF-ABCDEF123456");
        JwtException error = assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId(token));
        assertEquals("JWT subject must be a canonical UUID", error.getMessage());
    }

    @Test
    void path5_invalidToken_propagatesDecoderError() {
        // WB-A-12: decoder từ chối trước khi gán subject; lỗi không bị đổi thành lỗi UUID.
        assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId("not-a-jwt"));
    }

    @Test
    void additional_shortUuid_throwsCanonicalError() throws Exception {
        // WB-A-13: Java đọc được UUID rút gọn, nhưng ứng dụng chỉ nhận dạng chuẩn đủ 36 ký tự.
        String token = signedToken("1-1-1-1-1");
        JwtException error = assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId(token));
        assertEquals("JWT subject must be a canonical UUID", error.getMessage());
    }

    @Test
    void additional_expiredToken_isRejected() throws Exception {
        // WB-A-14: tạo thời hạn đã qua để kiểm tra ngay, không dùng sleep hoặc chờ hết hạn.
        Instant now = Instant.now();
        String token = signedToken(SUBJECT, now.minusSeconds(120), now.minusSeconds(60), KEY);
        assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId(token));
    }

    @Test
    void additional_wrongSignature_isRejected() throws Exception {
        // WB-A-15: các claim hợp lệ nhưng chữ ký được tạo bằng khóa khác.
        Instant now = Instant.now();
        byte[] otherKey = "another-white-box-key-at-least-32-bytes-24810126".getBytes(StandardCharsets.UTF_8);
        String token = signedToken(SUBJECT, now.minusSeconds(10), now.plusSeconds(300), otherKey);
        assertThrows(JwtException.class, () -> tokens.verifyAndGetUserId(token));
    }

    private String signedToken(String subject) throws Exception {
        Instant now = Instant.now();
        return signedToken(subject, now.minusSeconds(10), now.plusSeconds(300), KEY);
    }

    private String signedToken(String subject, Instant issuedAt, Instant expiresAt, byte[] key) throws Exception {
        // Ký token ngay trong test để điều khiển riêng subject, thời hạn và khóa ký.
        var claims = new JWTClaimsSet.Builder()
                .issuer("white-box-issuer")
                .audience("white-box-app")
                .subject(subject)
                .issueTime(Date.from(issuedAt))
                .expirationTime(Date.from(expiresAt))
                .build();
        // Gắn nhãn thuật toán (header) và ghép với Payload
        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        // Ký bảo mật
        jwt.sign(new MACSigner(key));
        return jwt.serialize();
    }
}
