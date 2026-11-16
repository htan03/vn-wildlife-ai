package org.vnwildlife.backend.species.dto;

import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.enums.*;
import java.time.Instant;
import java.util.*;

public record SpeciesDetailResponse(
        UUID id,
        String modelClassCode,
        String displayName,
        AnimalGroup animalGroup,
        List<String> localNames,
        String scientificName,
        String summary,
        String descriptionHtml,
        String identificationFeatures,
        String habitat,
        String distributionText,
        ConservationStatus conservationStatus,
        String conservationSource,
        KnowledgeStatus dangerStatus,
        Set<HazardTag> hazardTags,
        String dangerDescription,
        String safetyAdvice,
        List<String> referenceSources,
        LocationVisibility locationVisibility,
        boolean active,
        Instant createdAt,
        Instant updatedAt,
        String coverImageUrl
) {
    public static SpeciesDetailResponse from(Species species, String coverImageUrl, String sanitizedHtml) {
        return new SpeciesDetailResponse(
                species.getId(),
                species.getModelClassCode(),
                species.getDisplayName(),
                species.getAnimalGroup(),
                List.copyOf(species.getLocalNames()),
                species.getScientificName(),
                species.getSummary(),
                sanitizedHtml,
                species.getIdentificationFeatures(),
                species.getHabitat(),
                species.getDistributionText(),
                species.getConservationStatus(),
                species.getConservationSource(),
                species.getDangerStatus(),
                Set.copyOf(species.getHazardTags()),
                species.getDangerDescription(),
                species.getSafetyAdvice(),
                List.copyOf(species.getReferenceSources()),
                species.getLocationVisibility(),
                species.isActive(),
                species.getCreatedAt(),
                species.getUpdatedAt(),
                coverImageUrl);
    }
}
