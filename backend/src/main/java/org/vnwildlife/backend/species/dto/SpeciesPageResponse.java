package org.vnwildlife.backend.species.dto;

import org.springframework.data.domain.Page;
import java.util.List;

public record SpeciesPageResponse(List<SpeciesListResponse> content, int number, int size,
                                  long totalElements, int totalPages, boolean first, boolean last) {
    public static SpeciesPageResponse from(Page<SpeciesListResponse> page) {
        return new SpeciesPageResponse(page.getContent(), page.getNumber(), page.getSize(),
                page.getTotalElements(), page.getTotalPages(), page.isFirst(), page.isLast());
    }
}
