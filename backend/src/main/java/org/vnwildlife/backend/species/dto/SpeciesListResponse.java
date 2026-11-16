package org.vnwildlife.backend.species.dto;

import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.enums.*;
import java.time.Instant;
import java.util.*;

// DTO gọn cho bảng danh sách
public record SpeciesListResponse(
        UUID id,
        String modelClassCode,
        String displayName,
        AnimalGroup animalGroup,
        String scientificName,
        String summary,
        ConservationStatus conservationStatus,
        boolean active,
        Instant updatedAt,
        String coverImageUrl
) {
    public static SpeciesListResponse from(Species species, String coverImageUrl) {
        return new SpeciesListResponse(
                species.getId(),
                species.getModelClassCode(),
                species.getDisplayName(),
                species.getAnimalGroup(),
                species.getScientificName(),
                species.getSummary(),
                species.getConservationStatus(),
                species.isActive(),
                species.getUpdatedAt(),
                coverImageUrl);
    }
}
