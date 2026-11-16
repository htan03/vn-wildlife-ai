package org.vnwildlife.backend.species.service;

import org.owasp.html.HtmlPolicyBuilder;
import org.owasp.html.PolicyFactory;
import org.springframework.stereotype.Component;
import java.net.URI;

@Component
public class SpeciesHtmlSanitizer {
    // Không cho style, event handler, ảnh, iframe hoặc script. Liên kết phải là URL http/https đầy đủ.
    private static final PolicyFactory POLICY = new HtmlPolicyBuilder()
            .allowElements("p", "br", "strong", "em", "ul", "ol", "li", "h2", "h3", "blockquote", "a")
            .allowUrlProtocols("http", "https")
            .allowAttributes("href").matching((element, attribute, value) -> isHttpUrl(value) ? value : null)
            .onElements("a")
            .requireRelNofollowOnLinks()
            .toFactory();

    public String sanitize(String html) {
        if (html == null || html.isBlank()) {
            return null;
        }
        String clean = POLICY.sanitize(html);
        return clean.isBlank() ? null : clean;
    }

    public static boolean isHttpUrl(String value) {
        // Chỉ kiểm tra cấu trúc URL, không tải trang từ URL; hàm này không tạo request mạng từ backend.
        if (value == null) return false;
        try {
            URI uri = URI.create(value);
            return ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null;
        } catch (IllegalArgumentException exception) {
            return false;
        }
    }
}
