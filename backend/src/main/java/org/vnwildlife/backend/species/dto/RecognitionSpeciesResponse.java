package org.vnwildlife.backend.species.dto;

import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.enums.*;
import java.time.Instant;
import java.util.*;

// Dữ liệu cơ bản để ứng dụng lưu cục bộ sau này; không chứa descriptionHtml, confidence hoặc class index.
public record RecognitionSpeciesResponse(
        UUID id,
        String modelClassCode,
        String displayName,
        AnimalGroup animalGroup,
        List<String> localNames,
        String scientificName,
        String summary,
        ConservationStatus conservationStatus,
        String conservationSource,
        KnowledgeStatus dangerStatus,
        Set<HazardTag> hazardTags,
        String dangerDescription,
        String safetyAdvice,
        List<String> referenceSources,
        Instant updatedAt,
        String coverImageUrl
) {
    public static RecognitionSpeciesResponse from(Species species, String coverImageUrl) {
        return new RecognitionSpeciesResponse(
                species.getId(),
                species.getModelClassCode(),
                species.getDisplayName(),
                species.getAnimalGroup(),
                List.copyOf(species.getLocalNames()),
                species.getScientificName(),
                species.getSummary(),
                species.getConservationStatus(),
                species.getConservationSource(),
                species.getDangerStatus(),
                Set.copyOf(species.getHazardTags()),
                species.getDangerDescription(),
                species.getSafetyAdvice(),
                List.copyOf(species.getReferenceSources()),
                species.getUpdatedAt(),
                coverImageUrl);
    }
}
