package org.vnwildlife.backend.map.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.vnwildlife.backend.map.dto.MapObservationResponse;
import org.vnwildlife.backend.map.service.MapService;

import java.util.List;
import java.util.UUID;

// Dữ liệu cho trang Bản đồ nội bộ. SecurityConfig đã giới hạn /api/admin/** cho ADMIN (session).
@RestController
@RequestMapping("/api/admin/map")
public class AdminMapController {
    private final MapService mapService;

    public AdminMapController(MapService mapService) {
        this.mapService = mapService;
    }

    // GET /api/admin/map/observations hoặc ?speciesId=... để lọc theo loài xác nhận
    @GetMapping("/observations")
    public List<MapObservationResponse> observations(@RequestParam(required = false) UUID speciesId) {
        return mapService.listObservations(speciesId);
    }
}
