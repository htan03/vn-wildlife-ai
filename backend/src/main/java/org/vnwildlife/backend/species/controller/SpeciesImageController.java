package org.vnwildlife.backend.species.controller;

import org.springframework.core.io.Resource;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.vnwildlife.backend.species.service.SpeciesService;

@RestController
@RequestMapping("/media/species")
public class SpeciesImageController {
    private final SpeciesService service;

    public SpeciesImageController(SpeciesService service) {
        this.service = service;
    }

    @GetMapping("/{key}")
    public ResponseEntity<Resource> image(@PathVariable String key, Authentication authentication) {
        boolean admin = authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
        // Không cache để ảnh của mục vừa ngừng hoạt động không tiếp tục được phục vụ từ cache HTTP.
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(key.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG)
                .header("X-Content-Type-Options", "nosniff")
                .body(service.getCover(key, admin));
    }
}
