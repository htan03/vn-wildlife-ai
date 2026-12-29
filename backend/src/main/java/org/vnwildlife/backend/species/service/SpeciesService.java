package org.vnwildlife.backend.species.service;

import org.springframework.data.domain.Page;
import org.vnwildlife.backend.media.ImageStore.StoredImage;
import org.springframework.web.multipart.MultipartFile;
import org.vnwildlife.backend.species.dto.*;
import org.vnwildlife.backend.species.enums.AnimalGroup;
import java.util.*;
import java.util.function.BooleanSupplier;

public interface SpeciesService {
    Page<SpeciesListResponse> search(int page, int size, String keyword, Boolean active, AnimalGroup animalGroup);
    SpeciesDetailResponse getById(UUID id);
    SpeciesDetailResponse getActiveById(UUID id);
    List<RecognitionSpeciesResponse> getRecognitionCatalog();
    SpeciesDetailResponse create(SpeciesRequest request);
    SpeciesDetailResponse update(UUID id, SpeciesRequest request);
    SpeciesDetailResponse changeActive(UUID id, boolean active);
    SpeciesDetailResponse uploadCover(UUID id, MultipartFile file);
    Optional<StoredImage> getCover(String key, boolean administrator, BooleanSupplier clientHasCurrentCover);
}
