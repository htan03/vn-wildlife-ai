package org.vnwildlife.backend.species.service.imp;

import org.springframework.data.domain.*;
import org.vnwildlife.backend.media.ImageStore.StoredImage;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.vnwildlife.backend.species.dto.*;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.enums.AnimalGroup;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.species.service.*;
import java.util.*;
import java.util.function.BooleanSupplier;

@Service
@Transactional(readOnly = true)
public class SpeciesServiceImpl implements SpeciesService {
    private final SpeciesRepository repository;
    private final SpeciesHtmlSanitizer sanitizer;
    private final SpeciesImageStorage images;

    public SpeciesServiceImpl(SpeciesRepository repository, SpeciesHtmlSanitizer sanitizer,
                              SpeciesImageStorage images) {
        this.repository = repository;
        this.sanitizer = sanitizer;
        this.images = images;
    }

    @Override
    public Page<SpeciesListResponse> search(int page, int size, String keyword, Boolean active, AnimalGroup animalGroup) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "page phải >= 0, size từ 1 đến 100");
        }
        if (keyword != null && keyword.length() > 255) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Từ khóa tối đa 255 ký tự");
        }
        // Bảo toàn ý nghĩa tìm chuỗi thường: %, _ và ! trong từ khóa không trở thành wildcard của LIKE.
        // Tên hiển thị dùng để sắp xếp, ID làm tiêu chí phụ để các bản ghi trùng tên có thứ tự ổn định.
        String pattern = keyword == null || keyword.isBlank() ? null
                : "%" + keyword.strip().toLowerCase(Locale.ROOT)
                .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
        return repository.search(pattern, active, animalGroup,
                        PageRequest.of(page, size, Sort.by("displayName", "id")))
                .map(species -> SpeciesListResponse.from(species, images.url(species.getCoverImageKey())));
    }

    @Override
    public SpeciesDetailResponse getById(UUID id) {
        return detail(repository.findById(id).orElseThrow(this::notFound));
    }

    @Override
    public SpeciesDetailResponse getActiveById(UUID id) {
        // Quyền công bố vị trí không làm ẩn bài Wiki; chỉ active quyết định API đọc.
        return detail(repository.findByIdAndActiveTrue(id).orElseThrow(this::notFound));
    }

    @Override
    public List<RecognitionSpeciesResponse> getRecognitionCatalog() {
        return repository.findByActiveTrueAndModelClassCodeIsNotNullOrderByModelClassCodeAsc().stream()
                .map(species -> RecognitionSpeciesResponse.from(species, images.url(species.getCoverImageKey())))
                .toList();
    }

    @Override
    @Transactional
    public SpeciesDetailResponse create(SpeciesRequest request) {
        Species species = new Species(request.displayName());
        apply(species, request);
        return detail(repository.saveAndFlush(species));
    }

    @Override
    @Transactional
    public SpeciesDetailResponse update(UUID id, SpeciesRequest request) {
        Species species = repository.findForUpdate(id).orElseThrow(this::notFound);
        apply(species, request);
        species.touch();
        return detail(repository.saveAndFlush(species));
    }

    @Override
    @Transactional
    public SpeciesDetailResponse changeActive(UUID id, boolean active) {
        Species species = repository.findForUpdate(id).orElseThrow(this::notFound);
        species.changeActive(active);
        species.touch();
        return detail(repository.saveAndFlush(species));
    }

    @Override
    @Transactional
    public SpeciesDetailResponse uploadCover(UUID id, MultipartFile file) {
        Species species = repository.findForUpdate(id).orElseThrow(this::notFound);
        String oldKey = species.getCoverImageKey();
        String newKey = images.store(file);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                images.delete(status == STATUS_COMMITTED ? oldKey : newKey);
            }
        });
        species.replaceCover(newKey);
        species.touch();
        return detail(repository.saveAndFlush(species));
    }

    private void apply(Species species, SpeciesRequest request) {
        if (request.referenceSources().stream().anyMatch(url -> !SpeciesHtmlSanitizer.isHttpUrl(url))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Nguồn tham khảo phải là URL http/https đầy đủ, không chứa thông tin đăng nhập");
        }
        species.updateNames(request.displayName(), request.localNames(), request.scientificName());
        species.changeAnimalGroup(request.animalGroup());
        species.updateWiki(request.summary(), sanitizer.sanitize(request.descriptionHtml()),
                request.identificationFeatures(), request.habitat(), request.distributionText());
        species.updateConservation(request.conservationStatus(), request.conservationSource(),
                request.referenceSources());
        species.updateSafety(request.dangerStatus(), request.hazardTags(),
                request.dangerDescription(), request.safetyAdvice());
        species.changeVisibility(request.locationVisibility());
        species.changeActive(request.active());
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Optional<StoredImage> getCover(String key, boolean administrator, BooleanSupplier clientHasCurrentCover) {
        // Repository kiểm tra quyền hiển thị trong transaction đọc ngắn, trước khi tải ảnh.
        boolean visible = administrator ? repository.existsByCoverImageKey(key)
                : repository.existsByCoverImageKeyAndActiveTrue(key);
        if (!visible) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy ảnh");
        // Chỉ xét bản cache sau khi kiểm tra key còn được tham chiếu và người gọi có quyền xem.
        if (clientHasCurrentCover.getAsBoolean()) return Optional.empty();
        return Optional.of(images.load(key));
    }

    private SpeciesDetailResponse detail(Species species) {
        return SpeciesDetailResponse.from(species, images.url(species.getCoverImageKey()),
                sanitizer.sanitize(species.getDescriptionHtml()));
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Không tìm thấy mục động vật");
    }
}
