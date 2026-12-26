package org.vnwildlife.backend.whitebox.species;

import org.junit.jupiter.api.Test;
import org.vnwildlife.backend.species.service.SpeciesHtmlSanitizer;

import static org.junit.jupiter.api.Assertions.*;

class SpeciesHtmlSanitizerWhiteBoxTests {

    @Test
    void path1_httpsUrl_returnsTrue() {
        // WB-A-01: đường pilot, HTTPS có host và không chứa thông tin đăng nhập.
        assertTrue(SpeciesHtmlSanitizer.isHttpUrl("https://example.com/wiki"));
    }

    @Test
    void path2_nullValue_returnsFalse() {
        // WB-A-02: dừng ngay ở điều kiện null, chưa tạo URI.
        assertFalse(SpeciesHtmlSanitizer.isHttpUrl(null));
    }

    @Test
    void path3_invalidUri_returnsFalse() {
        // WB-A-03: dấu cách làm URI.create ném IllegalArgumentException, đi vào catch.
        assertFalse(SpeciesHtmlSanitizer.isHttpUrl("https://exa mple.com"));
    }

    @Test
    void path4_httpUrl_returnsTrue() {
        // WB-A-04: vế HTTPS sai nhưng vế HTTP đúng; vẫn phải kiểm tra host và userInfo.
        assertTrue(SpeciesHtmlSanitizer.isHttpUrl("http://example.com/wiki"));
    }

    @Test
    void path5_otherScheme_returnsFalse() {
        // WB-A-05: cả hai vế kiểm tra giao thức đều sai; các vế && phía sau không chạy.
        assertFalse(SpeciesHtmlSanitizer.isHttpUrl("ftp://example.com/wiki"));
    }

    @Test
    void path6_missingHost_returnsFalse() {
        // WB-A-06: URI hợp lệ và có scheme HTTPS, nhưng không có host.
        assertFalse(SpeciesHtmlSanitizer.isHttpUrl("https:wiki"));
    }

    @Test
    void path7_userInfoPresent_returnsFalse() {
        // WB-A-07: URL có host nhưng chứa user:password nên không được chấp nhận.
        assertFalse(SpeciesHtmlSanitizer.isHttpUrl("https://user:pass@example.com/wiki"));
    }
}
