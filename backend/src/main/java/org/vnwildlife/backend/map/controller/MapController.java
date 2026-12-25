package org.vnwildlife.backend.map.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.vnwildlife.backend.map.dto.MapDensityResponse;
import org.vnwildlife.backend.map.service.MapService;

// Bản đồ thực địa cho app Flutter. ApiSecurityConfig yêu cầu JWT.
@RestController
@RequestMapping("/api/map")
public class MapController {
    private final MapService mapService;

    public MapController(MapService mapService) {
        this.mapService = mapService;
    }

    // GET /api/map/density
    @GetMapping("/density")
    public MapDensityResponse density() {
        return mapService.getDensity();
    }
}
