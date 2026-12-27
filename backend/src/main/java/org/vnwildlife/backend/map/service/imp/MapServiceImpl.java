package org.vnwildlife.backend.map.service.imp;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.vnwildlife.backend.map.dto.MapDensityResponse;
import org.vnwildlife.backend.map.dto.MapObservationResponse;
import org.vnwildlife.backend.map.service.MapService;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.SubmissionLocation;
import org.vnwildlife.backend.submission.repository.SubmissionLocationRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.vnwildlife.backend.map.dto.MapRegionFilter;
import org.vnwildlife.backend.map.dto.MapRegionsResponse;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.species.enums.ConservationStatus;
import org.vnwildlife.backend.species.enums.LocationVisibility;
import org.vnwildlife.backend.species.service.SpeciesImageStorage;

import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class MapServiceImpl implements MapService {
    private static final double CELL_SIZE = 0.1;

    private final SubmissionLocationRepository locationRepository;

    private static final Instant OPEN_END = Instant.parse("+10000-01-02T00:00:00Z");
    private static final List<ConservationStatus> THREATENED = Arrays.stream(ConservationStatus.values())
            .filter(ConservationStatus::isThreatened).toList();
    private final SpeciesRepository speciesRepository;
    private final SpeciesImageStorage images;

    public MapServiceImpl(SubmissionLocationRepository locationRepository, SpeciesRepository speciesRepository,
                          SpeciesImageStorage images) {
        this.locationRepository = locationRepository;
        this.speciesRepository = speciesRepository;
        this.images = images;
    }

    // (1) Hàm gọi: AdminMapController, GET /api/admin/map/observations
    @Override
    @Transactional(readOnly = true)
    public List<MapObservationResponse> listObservations(UUID speciesId) {
        // Không chọn loài -> lấy tất cả; có chọn -> chỉ lấy loài đó
        List<SubmissionLocation> locations = speciesId == null
                ? locationRepository.findBySubmission_Status(SubmissionStatus.APPROVED)
                : locationRepository.findBySubmission_StatusAndSubmission_ConfirmedSpecies_Id(
                        SubmissionStatus.APPROVED, speciesId);
        return locations.stream().map(MapObservationResponse::from).toList();
    }

    // (2) Hàm gọi: MapController, GET /api/map/density
    @Override
    @Transactional(readOnly = true)
    public MapDensityResponse getDensity() {
        // Việc 1: lấy ghi nhận đã duyệt có vị trí, bỏ loài nhạy cảm và loài đã ẩn, rồi đếm theo ô
        Map<GridCell, Long> counts = locationRepository.findBySubmission_Status(SubmissionStatus.APPROVED)
                .stream()
                .filter(location -> location.getSubmission().getConfirmedSpecies().isActive())
                .filter(location -> !location.getSubmission().getConfirmedSpecies().isSensitive())
                .collect(Collectors.groupingBy(GridCell::of, Collectors.counting()));

        // Việc 2: đổi mỗi ô thành tâm ô + số lượt. Tọa độ thật dừng lại ở đây, không ra khỏi server.
        List<MapDensityResponse.Cell> cells = counts.entrySet().stream()
                .map(entry -> new MapDensityResponse.Cell(
                        GridCell.center(entry.getKey().row()),
                        GridCell.center(entry.getKey().column()),
                        entry.getValue()))
                .toList();
        return new MapDensityResponse(CELL_SIZE, cells);
    }

    @Override
    @Transactional(readOnly = true)
    public List<MapRegionsResponse.SpeciesOption> listPublicSpecies() {
        return speciesRepository.findByActiveTrueOrderByDisplayNameAsc().stream()
                .filter(species -> !species.isSensitive())
                .map(species -> new MapRegionsResponse.SpeciesOption(
                        species.getId(), species.getDisplayName(), cover(species)))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public MapRegionsResponse listRegions(MapRegionFilter filter) {
        var locations = loadPublicLocations(filter, GridWindow.of(filter.bounds()));
        var grouped = locations.stream().collect(Collectors.groupingBy(GridCell::observationCell));
        var regions = grouped.entrySet().stream()
                .sorted(Map.Entry.comparingByKey(Comparator.comparingInt(GridCell::row)
                        .thenComparingInt(GridCell::column)))
                .map(entry -> region(entry.getKey(), entry.getValue()))
                .toList();
        return new MapRegionsResponse(CELL_SIZE, summary(locations), regions);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<MapRegionsResponse.Detail> regionDetail(String regionId, MapRegionFilter filter) {
        var cell = GridCell.parse(regionId);
        if (!GridWindow.of(filter.bounds()).contains(cell)) return Optional.empty();
        var locations = loadPublicLocations(filter,
                new GridWindow(cell.row(), cell.column(), cell.row(), cell.column(), false));
        if (locations.isEmpty()) return Optional.empty();
        var summary = summary(locations);
        return Optional.of(new MapRegionsResponse.Detail(CELL_SIZE,
                cell.region(summary.count(), summary.speciesCount()), summary));
    }

    private List<SubmissionLocation> loadPublicLocations(MapRegionFilter filter, GridWindow window) {
        var locations = locationRepository.findPublicMapLocations(
                SubmissionStatus.APPROVED, LocationVisibility.PUBLIC, THREATENED,
                filter.speciesId(), filter.ownerId(), filter.fromInclusive(),
                filter.toExclusive() == null ? OPEN_END : filter.toExclusive(),
                edge(window.south()), edge(window.west()), edge(window.north() + 1),
                edge(window.east() + 1), window.wrap());
        // SQL đọc cả biên trên; bỏ điểm thuộc ô kề để tổng của ô luôn ổn định.
        return locations.stream().filter(location -> window.contains(GridCell.observationCell(location))).toList();
    }

    private static double edge(int index) {
        return index / 10.0;
    }

    private MapRegionsResponse.Summary summary(List<SubmissionLocation> locations) {
        var counts = locations.stream().collect(Collectors.groupingBy(
                location -> location.getSubmission().getConfirmedSpecies(), Collectors.counting()));
        var species = counts.entrySet().stream()
                .map(entry -> new MapRegionsResponse.SpeciesCount(entry.getKey().getId(),
                        entry.getKey().getDisplayName(), cover(entry.getKey()), entry.getValue()))
                .sorted(Comparator.comparingLong(MapRegionsResponse.SpeciesCount::count).reversed()
                        .thenComparing(MapRegionsResponse.SpeciesCount::name)
                        .thenComparing(MapRegionsResponse.SpeciesCount::speciesId))
                .toList();
        var latest = locations.stream().map(location -> location.getSubmission().getCapturedAt())
                .max(Comparator.naturalOrder()).orElse(null);
        return new MapRegionsResponse.Summary(locations.size(), species.size(), latest, species);
    }

    private String cover(Species species) {
        return images.url(species.getCoverImageKey());
    }

    private MapRegionsResponse.Region region(GridCell cell, List<SubmissionLocation> locations) {
        int speciesCount = (int) locations.stream()
                .map(location -> location.getSubmission().getConfirmedSpecies().getId()).distinct().count();
        return cell.region(locations.size(), speciesCount);
    }

    private record GridWindow(int south, int west, int north, int east, boolean wrap) {
        static GridWindow of(MapRegionFilter.Bounds bounds) {
            return new GridWindow(GridCell.index(bounds.south()), GridCell.index(bounds.west()),
                    GridCell.index(Math.nextDown(bounds.north())), GridCell.index(Math.nextDown(bounds.east())),
                    bounds.west() > bounds.east());
        }

        boolean contains(GridCell cell) {
            return cell.row() >= south && cell.row() <= north
                    && (wrap ? cell.column() >= west || cell.column() <= east
                             : cell.column() >= west && cell.column() <= east);
        }
    }

    // Số thứ tự của một ô trên lưới 0,1 độ. Ví dụ vĩ độ 10,762 -> hàng 107 (từ 10,7 đến dưới 10,8).
    private record GridCell(int row, int column) {

        static GridCell of(SubmissionLocation location) {
            return new GridCell(index(location.getLatitude()), index(location.getLongitude()));
        }

        static GridCell observationCell(SubmissionLocation location) {
            return new GridCell(Math.min(899, index(location.getLatitude())),
                    Math.min(1799, index(location.getLongitude())));
        }

        static GridCell parse(String id) {
            if (id.matches("-?\\d{1,3}:-?\\d{1,4}")) {
                var parts = id.split(":");
                var cell = new GridCell(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]));
                if (cell.row >= -900 && cell.row <= 899 && cell.column >= -1800 && cell.column <= 1799) {
                    return cell;
                }
            }
            throw new IllegalArgumentException("Mã vùng bản đồ không hợp lệ.");
        }

        MapRegionsResponse.Region region(long count, int speciesCount) {
            return new MapRegionsResponse.Region(row + ":" + column, center(row), center(column),
                    count, speciesCount);
        }

        // Nhân 10 rồi làm tròn XUỐNG. Dùng BigDecimal vì double nhân 10 có thể lệch ở ranh giới ô.
        private static int index(double degrees) {
            return BigDecimal.valueOf(degrees).movePointRight(1)
                    .setScale(0, RoundingMode.FLOOR).intValueExact();
        }

        // Tâm ô = mép dưới + 0,05. Ví dụ hàng 107 -> 10,75.
        static double center(int index) {
            return BigDecimal.valueOf(index * 10L + 5, 2).doubleValue();
        }
    }
}
