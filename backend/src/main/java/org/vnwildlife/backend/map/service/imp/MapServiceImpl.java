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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class MapServiceImpl implements MapService {
    private static final double CELL_SIZE = 0.1;

    private final SubmissionLocationRepository locationRepository;

    public MapServiceImpl(SubmissionLocationRepository locationRepository) {
        this.locationRepository = locationRepository;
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
        // Việc 1: lấy ghi nhận đã duyệt có vị trí, bỏ loài nhạy cảm, rồi đếm theo ô
        Map<GridCell, Long> counts = locationRepository.findBySubmission_Status(SubmissionStatus.APPROVED)
                .stream()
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

    // Số thứ tự của một ô trên lưới 0,1 độ. Ví dụ vĩ độ 10,762 -> hàng 107 (từ 10,7 đến dưới 10,8).
    private record GridCell(int row, int column) {

        static GridCell of(SubmissionLocation location) {
            return new GridCell(index(location.getLatitude()), index(location.getLongitude()));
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
