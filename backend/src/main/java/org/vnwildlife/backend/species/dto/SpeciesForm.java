package org.vnwildlife.backend.species.dto;

import org.vnwildlife.backend.species.enums.*;
import java.util.*;

public class SpeciesForm {
    private String displayName;
    private AnimalGroup animalGroup = AnimalGroup.UNKNOWN;
    private String localNames;
    private String scientificName;
    private String summary;
    private String descriptionHtml;
    private String identificationFeatures;
    private String habitat;
    private String distributionText;
    private ConservationStatus conservationStatus = ConservationStatus.UNKNOWN;
    private String conservationSource;
    private KnowledgeStatus dangerStatus = KnowledgeStatus.UNKNOWN;
    private Set<HazardTag> hazardTags = new LinkedHashSet<>();
    private String dangerDescription;
    private String safetyAdvice;
    private String referenceSources;
    private LocationVisibility locationVisibility = LocationVisibility.ADMIN_ONLY;
    private Boolean active = true;

    public static SpeciesForm from(SpeciesDetailResponse species) {
        SpeciesForm form = new SpeciesForm();
        form.displayName = species.displayName();
        form.animalGroup = species.animalGroup();
        form.localNames = String.join("\n", species.localNames());
        form.scientificName = species.scientificName();
        form.summary = species.summary();
        form.descriptionHtml = species.descriptionHtml();
        form.identificationFeatures = species.identificationFeatures();
        form.habitat = species.habitat();
        form.distributionText = species.distributionText();
        form.conservationStatus = species.conservationStatus();
        form.conservationSource = species.conservationSource();
        form.dangerStatus = species.dangerStatus();
        form.hazardTags = new LinkedHashSet<>(species.hazardTags());
        form.dangerDescription = species.dangerDescription();
        form.safetyAdvice = species.safetyAdvice();
        form.referenceSources = String.join("\n", species.referenceSources());
        form.locationVisibility = species.locationVisibility();
        form.active = species.active();
        return form;
    }

    public SpeciesRequest toRequest() {
        return new SpeciesRequest(displayName, animalGroup, lines(localNames), scientificName, summary,
                descriptionHtml, identificationFeatures, habitat, distributionText, conservationStatus,
                conservationSource, dangerStatus, hazardTags, dangerDescription, safetyAdvice,
                lines(referenceSources), locationVisibility, active);
    }

    private static List<String> lines(String value) {
        // Mỗi dòng là một phần tử
        return value == null ? List.of() : value.lines().map(String::strip).filter(line -> !line.isEmpty()).toList();
    }

    // Spring MVC dùng setter để bind tham số form; Thymeleaf dùng getter để hiển thị dữ liệu.
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String value) { displayName = value; }
    public AnimalGroup getAnimalGroup() { return animalGroup; }
    public void setAnimalGroup(AnimalGroup value) { animalGroup = value; }
    public String getLocalNames() { return localNames; }
    public void setLocalNames(String value) { localNames = value; }
    public String getScientificName() { return scientificName; }
    public void setScientificName(String value) { scientificName = value; }
    public String getSummary() { return summary; }
    public void setSummary(String value) { summary = value; }
    public String getDescriptionHtml() { return descriptionHtml; }
    public void setDescriptionHtml(String value) { descriptionHtml = value; }
    public String getIdentificationFeatures() { return identificationFeatures; }
    public void setIdentificationFeatures(String value) { identificationFeatures = value; }
    public String getHabitat() { return habitat; }
    public void setHabitat(String value) { habitat = value; }
    public String getDistributionText() { return distributionText; }
    public void setDistributionText(String value) { distributionText = value; }
    public ConservationStatus getConservationStatus() { return conservationStatus; }
    public void setConservationStatus(ConservationStatus value) { conservationStatus = value; }
    public String getConservationSource() { return conservationSource; }
    public void setConservationSource(String value) { conservationSource = value; }
    public KnowledgeStatus getDangerStatus() { return dangerStatus; }
    public void setDangerStatus(KnowledgeStatus value) { dangerStatus = value; }
    public Set<HazardTag> getHazardTags() { return hazardTags; }
    public void setHazardTags(Set<HazardTag> value) { hazardTags = value; }
    public String getDangerDescription() { return dangerDescription; }
    public void setDangerDescription(String value) { dangerDescription = value; }
    public String getSafetyAdvice() { return safetyAdvice; }
    public void setSafetyAdvice(String value) { safetyAdvice = value; }
    public String getReferenceSources() { return referenceSources; }
    public void setReferenceSources(String value) { referenceSources = value; }
    public LocationVisibility getLocationVisibility() { return locationVisibility; }
    public void setLocationVisibility(LocationVisibility value) { locationVisibility = value; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean value) { active = value; }
}
