package org.vnwildlife.backend.map.service;

import org.vnwildlife.backend.map.dto.MapDensityResponse;
import org.vnwildlife.backend.map.dto.MapObservationResponse;

import org.vnwildlife.backend.map.dto.MapRegionFilter;
import org.vnwildlife.backend.map.dto.MapRegionsResponse;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MapService {

    // Bản đồ nội bộ (admin): từng ghi nhận, tọa độ chính xác. speciesId = null -> lấy mọi loài.
    List<MapObservationResponse> listObservations(UUID speciesId);

    // Bản đồ thực địa (app): số lượt theo ô 0,1 độ, đã bỏ loài nhạy cảm.
    MapDensityResponse getDensity();

    List<MapRegionsResponse.SpeciesOption> listPublicSpecies();

    MapRegionsResponse listRegions(MapRegionFilter filter);

    Optional<MapRegionsResponse.Detail> regionDetail(String regionId, MapRegionFilter filter);
}
