package org.vnwildlife.backend.map.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

// Tọa độ của vùng là tâm ô, không phải tọa độ chụp ảnh.
public record MapRegionsResponse(double cellSize, Summary summary, List<Region> regions) {
    public record SpeciesOption(UUID speciesId, String name, String coverImageUrl) {}
    public record SpeciesCount(UUID speciesId, String name, String coverImageUrl, long count) {}
    public record Summary(long count, int speciesCount, Instant latestCapturedAt, List<SpeciesCount> species) {}
    public record Region(String regionId, double latitude, double longitude, long count, int speciesCount) {}
    public record Detail(double cellSize, Region region, Summary summary) {}
}
