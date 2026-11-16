package org.vnwildlife.backend.species.dto;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import jakarta.validation.constraints.*;
import org.vnwildlife.backend.species.enums.*;

import java.util.List;
import java.util.Set;

public record SpeciesRequest(
        @NotBlank @Size(max = 150) String displayName,
        AnimalGroup animalGroup,
        @Size(max = 30) List<@NotBlank @Size(max = 150) String> localNames,
        @Size(max = 255) String scientificName,
        @Size(max = 500) String summary,
        @Size(max = 100000) String descriptionHtml,
        @Size(max = 10000) String identificationFeatures,
        @Size(max = 10000) String habitat,
        @Size(max = 10000) String distributionText,
        ConservationStatus conservationStatus,
        @Size(max = 1000) String conservationSource,
        KnowledgeStatus dangerStatus,
        Set<@NotNull HazardTag> hazardTags,
        @Size(max = 10000) String dangerDescription,
        @Size(max = 10000) String safetyAdvice,
        @Size(max = 30) List<@NotBlank @Size(max = 2048) String> referenceSources,
        LocationVisibility locationVisibility,
        Boolean active
) {
    public SpeciesRequest {
        displayName = trim(displayName);
        animalGroup = animalGroup == null ? AnimalGroup.UNKNOWN : animalGroup;
        scientificName = trim(scientificName);
        summary = trim(summary);
        identificationFeatures = trim(identificationFeatures);
        habitat = trim(habitat);
        distributionText = trim(distributionText);
        conservationSource = trim(conservationSource);
        dangerDescription = trim(dangerDescription);
        safetyAdvice = trim(safetyAdvice);
        localNames = localNames == null ? List.of() : localNames.stream().map(SpeciesRequest::trim).toList();
        referenceSources = referenceSources == null ? List.of()
                : referenceSources.stream().map(SpeciesRequest::trim).toList();
        hazardTags = hazardTags == null ? Set.of() : hazardTags;
        conservationStatus = conservationStatus == null ? ConservationStatus.UNKNOWN : conservationStatus;
        dangerStatus = dangerStatus == null ? KnowledgeStatus.UNKNOWN : dangerStatus;
        locationVisibility = locationVisibility == null ? LocationVisibility.ADMIN_ONLY : locationVisibility;
        active = active == null ? true : active;
    }

    private static String trim(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    @JsonAnySetter
    public void rejectUnknownField(String name, Object value) {
        throw new IllegalArgumentException("Trường không được phép: " + name);
    }
}
