package org.vnwildlife.backend.species.controller;

import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.vnwildlife.backend.species.dto.*;
import org.vnwildlife.backend.species.enums.AnimalGroup;
import org.vnwildlife.backend.species.service.SpeciesService;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/species")
public class AdminSpeciesController {
    private final SpeciesService service;

    public AdminSpeciesController(SpeciesService service) {
        this.service = service;
    }

    @GetMapping
    public SpeciesPageResponse list(@RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size,
                                    @RequestParam(required = false) String keyword,
                                    @RequestParam(required = false) Boolean active,
                                    @RequestParam(required = false) AnimalGroup animalGroup) {
        return SpeciesPageResponse.from(service.search(page, size, keyword, active, animalGroup));
    }

    @GetMapping("/{id}")
    public SpeciesDetailResponse detail(@PathVariable UUID id) {
        return service.getById(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public SpeciesDetailResponse create(@Valid @RequestBody SpeciesRequest request) {
        return service.create(request);
    }

    @PutMapping("/{id}")
    public SpeciesDetailResponse update(@PathVariable UUID id, @Valid @RequestBody SpeciesRequest request) {
        return service.update(id, request);
    }

    @PatchMapping("/{id}/active")
    public SpeciesDetailResponse changeActive(@PathVariable UUID id, @Valid @RequestBody SpeciesActiveRequest request) {
        return service.changeActive(id, request.active());
    }

    @PostMapping(value = "/{id}/cover-image", consumes = "multipart/form-data")
    public SpeciesDetailResponse uploadCover(@PathVariable UUID id, @RequestParam("file") MultipartFile file) {
        return service.uploadCover(id, file);
    }
}
