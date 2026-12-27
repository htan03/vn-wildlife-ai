package org.vnwildlife.backend.whitebox.map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.vnwildlife.backend.map.dto.MapDensityResponse.Cell;
import org.vnwildlife.backend.map.service.imp.MapServiceImpl;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.enums.ConservationStatus;
import org.vnwildlife.backend.species.enums.LocationVisibility;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.species.service.SpeciesImageStorage;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.submission.entity.SubmissionLocation;
import org.vnwildlife.backend.submission.repository.SubmissionLocationRepository;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

// Kiểm thử vòng lặp của MapServiceImpl.getDensity (WB-16): 0, 1, 2 phần tử và các điểm ở mép ô.
class MapDensityWhiteBoxTests {
    private SubmissionLocationRepository locations;
    private MapServiceImpl service;

    @BeforeEach
    void setUp() {
        locations = mock(SubmissionLocationRepository.class);
        // getDensity không dùng hai phần phụ thuộc sau, nên chỉ cần mock để tạo được service.
        service = new MapServiceImpl(locations, mock(SpeciesRepository.class), mock(SpeciesImageStorage.class));
    }

    @Test
    void loop0_empty_returnsNoCells() {
        // WB-16-01: chưa có ghi nhận nào.
        assertCells(Set.of());
    }

    @Test
    void loop1_onePublic_returnsCell() {
        // WB-16-02: trả tâm ô, không trả tọa độ thật.
        assertCells(Set.of(new Cell(10.75, 106.65, 1)), location(10.762, 106.66, false));
    }

    @Test
    void loop2_sameCell_counts2() {
        // WB-16-03: hai điểm cùng ô được cộng lại.
        assertCells(Set.of(new Cell(10.75, 106.65, 2)),
                location(10.762, 106.66, false), location(10.71, 106.69, false));
    }

    @Test
    void loop2_boundary_returnsTwoCells() {
        // WB-16-04: 10,8 là mép dưới của ô kế tiếp nên hai điểm thuộc hai ô.
        assertCells(Set.of(new Cell(10.75, 106.65, 1), new Cell(10.85, 106.65, 1)),
                location(10.7999, 106.66, false), location(10.8, 106.66, false));
    }

    @Test
    void filter_sensitive_removed() {
        // WB-16-05: loài nhạy cảm bị bỏ trước khi đếm.
        assertCells(Set.of(), location(10.762, 106.66, true));
    }

    @Test
    void filter_hiddenSpecies_removed() {
        // WB-16-07: loài đã ẩn bị bỏ, giống API vùng bản đồ.
        SubmissionLocation hidden = location(10.762, 106.66, false);
        hidden.getSubmission().getConfirmedSpecies().changeActive(false);
        assertCells(Set.of(), hidden);
    }

    @Test
    void negative_roundsDown() {
        // WB-16-06: tọa độ âm phải làm tròn XUỐNG. Nếu chỉ cắt phần thập phân thì -0,05 rơi nhầm vào ô 0,05.
        assertCells(Set.of(new Cell(-0.05, -0.05, 1)), location(-0.05, -0.05, false));
    }

    // Thứ tự ô không được quy định nên so sánh bằng Set, thêm số lượng để không bỏ sót ô lặp.
    private void assertCells(Set<Cell> expected, SubmissionLocation... data) {
        when(locations.findBySubmission_Status(SubmissionStatus.APPROVED)).thenReturn(List.of(data));
        var response = service.getDensity();
        assertEquals(0.1, response.cellSize());
        assertEquals(expected.size(), response.cells().size());
        assertEquals(expected, Set.copyOf(response.cells()));
    }

    private SubmissionLocation location(double latitude, double longitude, boolean sensitive) {
        Species species = new Species("Loài kiểm thử");
        species.updateConservation(ConservationStatus.LC, null, List.of());
        species.changeVisibility(sensitive ? LocationVisibility.ADMIN_ONLY : LocationVisibility.PUBLIC);
        Submission submission = new Submission();
        submission.setConfirmedSpecies(species);
        SubmissionLocation location = new SubmissionLocation();
        location.setSubmission(submission);
        location.setLatitude(latitude);
        location.setLongitude(longitude);
        return location;
    }
}
