package org.vnwildlife.backend.species.entity;

import jakarta.persistence.*;
import org.vnwildlife.backend.species.enums.*;
import java.time.Instant;
import java.util.*;

@Entity
@Table(name = "species", schema = "public")
public class Species {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "model_class_code", unique = true, length = 100, updatable = false)
    private String modelClassCode;

    @Column(name = "display_name", nullable = false, length = 150)
    private String displayName;

    @Enumerated(EnumType.STRING)
    @Column(name = "animal_group", nullable = false, length = 20)
    private AnimalGroup animalGroup = AnimalGroup.UNKNOWN;

    @ElementCollection
    @CollectionTable(name = "species_local_names", schema = "public", joinColumns = @JoinColumn(name = "species_id"))
    @OrderColumn(name = "position")
    @Column(name = "local_name", nullable = false, length = 150)
    private List<String> localNames = new ArrayList<>();

    @Column(name = "scientific_name", length = 255)
    private String scientificName;

    @Column(length = 500)
    private String summary;

    @Column(name = "description_html", columnDefinition = "text")
    private String descriptionHtml;

    @Column(name = "identification_features", columnDefinition = "text")
    private String identificationFeatures;

    @Column(columnDefinition = "text")
    private String habitat;

    @Column(name = "distribution_text", columnDefinition = "text")
    private String distributionText;

    @Enumerated(EnumType.STRING)
    @Column(name = "conservation_status", nullable = false, length = 20)
    private ConservationStatus conservationStatus = ConservationStatus.UNKNOWN;

    @Column(name = "conservation_source", length = 1000)
    private String conservationSource;

    @Enumerated(EnumType.STRING)
    @Column(name = "danger_status", nullable = false, length = 20)
    private KnowledgeStatus dangerStatus = KnowledgeStatus.UNKNOWN;

    @ElementCollection
    @CollectionTable(name = "species_hazard_tags", schema = "public", joinColumns = @JoinColumn(name = "species_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "hazard_tag", nullable = false, length = 30)
    private Set<HazardTag> hazardTags = new LinkedHashSet<>();

    @Column(name = "danger_description", columnDefinition = "text")
    private String dangerDescription;

    @Column(name = "safety_advice", columnDefinition = "text")
    private String safetyAdvice;

    @ElementCollection
    @CollectionTable(name = "species_reference_sources", schema = "public", joinColumns = @JoinColumn(name = "species_id"))
    @OrderColumn(name = "position")
    @Column(name = "source_url", nullable = false, length = 2048)
    private List<String> referenceSources = new ArrayList<>();

    @Column(name = "cover_image_key", length = 80)
    private String coverImageKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "location_visibility", nullable = false, length = 20)
    private LocationVisibility locationVisibility = LocationVisibility.ADMIN_ONLY;

    @Column(nullable = false)
    private boolean active = true;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Species() {
    }

    public Species(String displayName) {
        this.displayName = displayName;
    }

    // JPA gọi trước INSERT; client không được cung cấp thời gian tạo/cập nhật.
    @PrePersist
    protected void beforeInsert() {
        createdAt = Instant.now();
        updatedAt = createdAt;
    }

    // JPA gọi trước UPDATE khi phát hiện thuộc tính của entity đã thay đổi.
    @PreUpdate
    protected void beforeUpdate() {
        updatedAt = Instant.now();
    }

    public void changeAnimalGroup(AnimalGroup animalGroup) {
        this.animalGroup = Objects.requireNonNull(animalGroup);
    }

    public AnimalGroup getAnimalGroup() {
        return animalGroup;
    }

    public void updateNames(String displayName, List<String> localNames, String scientificName) {
        this.displayName = displayName;
        // Giữ collection do Hibernate đang theo dõi, chỉ thay các phần tử bên trong.
        this.localNames.clear();
        if (localNames != null) {
            this.localNames.addAll(localNames);
        }
        this.scientificName = scientificName;
    }

    public void updateWiki(String summary, String descriptionHtml, String identificationFeatures,
                           String habitat, String distributionText) {
        this.summary = summary;
        this.descriptionHtml = descriptionHtml;
        this.identificationFeatures = identificationFeatures;
        this.habitat = habitat;
        this.distributionText = distributionText;
    }

    public void updateConservation(ConservationStatus status, String source, List<String> references) {
        this.conservationStatus = status;
        this.conservationSource = source;
        this.referenceSources.clear();
        this.referenceSources.addAll(references);
    }

    public void updateSafety(KnowledgeStatus dangerStatus, Set<HazardTag> hazardTags,
                             String dangerDescription, String safetyAdvice) {
        this.dangerStatus = dangerStatus;
        this.hazardTags.clear();
        this.hazardTags.addAll(hazardTags);
        this.dangerDescription = dangerDescription;
        this.safetyAdvice = safetyAdvice;
    }

    public void changeVisibility(LocationVisibility visibility) {
        this.locationVisibility = visibility;
    }

    public void changeActive(boolean active) {
        this.active = active;
    }

    public void replaceCover(String key) {
        this.coverImageKey = key;
    }

    // Cập nhật cả khi chỉ thay danh sách con; JPA có thể không gọi PreUpdate cho trường hợp đó.
    public void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getModelClassCode() {
        return modelClassCode;
    }

    public String getDisplayName() {
        return displayName;
    }

    public List<String> getLocalNames() {
        return localNames;
    }

    public String getScientificName() {
        return scientificName;
    }

    public String getSummary() {
        return summary;
    }

    public String getDescriptionHtml() {
        return descriptionHtml;
    }

    public String getIdentificationFeatures() {
        return identificationFeatures;
    }

    public String getHabitat() {
        return habitat;
    }

    public String getDistributionText() {
        return distributionText;
    }

    public ConservationStatus getConservationStatus() {
        return conservationStatus;
    }

    public String getConservationSource() {
        return conservationSource;
    }

    public KnowledgeStatus getDangerStatus() {
        return dangerStatus;
    }

    public Set<HazardTag> getHazardTags() {
        return hazardTags;
    }

    public String getDangerDescription() {
        return dangerDescription;
    }

    public String getSafetyAdvice() {
        return safetyAdvice;
    }

    public List<String> getReferenceSources() {
        return referenceSources;
    }

    public String getCoverImageKey() {
        return coverImageKey;
    }

    // Loài nhạy cảm (SRS v1.3, mục 1.3): mức bảo tồn cần bảo vệ HOẶC vị trí chỉ quản trị viên được xem
    public boolean isSensitive() {
        return conservationStatus.isThreatened()
                || locationVisibility == LocationVisibility.ADMIN_ONLY;
    }

    public LocationVisibility getLocationVisibility() {
        return locationVisibility;
    }

    public boolean isActive() {
        return active;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

}
