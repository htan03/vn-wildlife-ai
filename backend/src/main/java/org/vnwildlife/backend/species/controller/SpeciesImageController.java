package org.vnwildlife.backend.species.controller;

import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.vnwildlife.backend.species.service.SpeciesService;

@RestController
@RequestMapping("/media/species")
public class SpeciesImageController {
    private static final CacheControl COVER_CACHE = CacheControl.noCache().cachePrivate();
    private final SpeciesService service;

    public SpeciesImageController(SpeciesService service) {
        this.service = service;
    }

    @GetMapping("/{key}")
    public ResponseEntity<Resource> image(@PathVariable String key, Authentication authentication,
            @RequestHeader(name = HttpHeaders.IF_NONE_MATCH, required = false) String ifNoneMatch) {
        boolean admin = authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        // Ảnh thay thế luôn nhận key mới; cache riêng phải xác minh lại quyền ở mỗi lần dùng.
        var etag = new ETag(key, false);
        var image = service.getCover(key, admin, () -> ifNoneMatch != null
                && ETag.parse(ifNoneMatch).stream().anyMatch(tag -> tag.isWildcard() || tag.compare(etag, false)));
        var response = ResponseEntity.status(image.isPresent() ? HttpStatus.OK : HttpStatus.NOT_MODIFIED)
                .cacheControl(COVER_CACHE)
                .eTag(etag.formattedTag())
                .varyBy(HttpHeaders.COOKIE, HttpHeaders.AUTHORIZATION)
                .header("X-Content-Type-Options", "nosniff");
        return image.map(cover -> response.contentType(cover.contentType()).body(cover.content()))
                .orElseGet(response::build);
    }
}
