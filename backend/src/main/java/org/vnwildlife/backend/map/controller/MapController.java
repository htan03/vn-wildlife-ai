package org.vnwildlife.backend.map.controller;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.vnwildlife.backend.auth.UserPrincipal;
import org.vnwildlife.backend.map.dto.MapRegionFilter;
import org.vnwildlife.backend.map.dto.MapRegionsResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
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

    @GetMapping("/species")
    public List<MapRegionsResponse.SpeciesOption> species() {
        return mapService.listPublicSpecies();
    }

    @GetMapping("/regions")
    public MapRegionsResponse regions(@ModelAttribute RegionQuery query,
                                      @AuthenticationPrincipal UserPrincipal principal) {
        return mapService.listRegions(query.filter(principal));
    }

    @GetMapping("/regions/{regionId}")
    public ResponseEntity<MapRegionsResponse.Detail> region(@PathVariable String regionId,
                                                             @ModelAttribute RegionQuery query,
                                                             @AuthenticationPrincipal UserPrincipal principal) {
        return ResponseEntity.of(mapService.regionDetail(regionId, query.filter(principal)));
    }

    public record RegionQuery(UUID speciesId,
                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
                              @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
                              Boolean mine, Double south, Double west, Double north, Double east) {
        MapRegionFilter filter(UserPrincipal principal) {
            return MapRegionFilter.of(speciesId, fromDate, toDate,
                    Boolean.TRUE.equals(mine) ? principal.getId() : null, south, west, north, east);
        }
    }
}
