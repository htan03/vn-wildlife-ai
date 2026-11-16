package org.vnwildlife.backend.species.controller;

import org.springframework.web.bind.annotation.*;
import org.vnwildlife.backend.species.dto.*;
import org.vnwildlife.backend.species.enums.AnimalGroup;
import org.vnwildlife.backend.species.service.SpeciesService;
import java.util.*;


//API chỉ đọc cho ứng dụng
@RestController
@RequestMapping("/api/species")
public class PublicSpeciesController {
    private final SpeciesService service;

    public PublicSpeciesController(SpeciesService service) {
        this.service = service;
    }

    @GetMapping
    public SpeciesPageResponse list(@RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size,
                                    @RequestParam(required = false) String keyword,
                                    @RequestParam(required = false) AnimalGroup animalGroup) {
        return SpeciesPageResponse.from(service.search(page, size, keyword, true, animalGroup));
    }

    @GetMapping("/recognition-catalog")
    public List<RecognitionSpeciesResponse> recognitionCatalog() {
        return service.getRecognitionCatalog();
    }

    @GetMapping("/{id}")
    public SpeciesDetailResponse detail(@PathVariable UUID id) {
        return service.getActiveById(id);
    }
}
