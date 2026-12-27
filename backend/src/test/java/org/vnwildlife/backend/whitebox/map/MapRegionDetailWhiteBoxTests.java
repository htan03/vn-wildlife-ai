package org.vnwildlife.backend.whitebox.map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.vnwildlife.backend.map.dto.MapRegionFilter;
import org.vnwildlife.backend.map.dto.MapRegionsResponse;
import org.vnwildlife.backend.map.service.imp.MapServiceImpl;
import org.vnwildlife.backend.species.entity.Species;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.species.service.SpeciesImageStorage;
import org.vnwildlife.backend.submission.entity.Submission;
import org.vnwildlife.backend.submission.entity.SubmissionLocation;
import org.vnwildlife.backend.submission.repository.SubmissionLocationRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.*;

// Kiểm thử đường đi của MapServiceImpl.regionDetail kèm GridCell.parse (WB-27) và GridWindow.contains (WB-28).
class MapRegionDetailWhiteBoxTests {
    private SubmissionLocationRepository locations;
    private MapServiceImpl service;

    @BeforeEach
    void setUp() {
        locations = mock(SubmissionLocationRepository.class);
        service = new MapServiceImpl(locations, mock(SpeciesRepository.class), mock(SpeciesImageStorage.class));
    }

    @Test
    void detail1_hasObservation_returnsSummary() {
        // WB-27-01: chỉ trả tâm ô, không trả tọa độ thật.
        found(10.762, 106.66);
        MapRegionsResponse.Detail detail = world("107:1066").orElseThrow();
        assertEquals(new MapRegionsResponse.Region("107:1066", 10.75, 106.65, 1, 1), detail.region());
        assertEquals(1, detail.summary().count());
        assertEquals("Loài kiểm thử", detail.summary().species().getFirst().name());
    }

    @Test
    void detail2_wrongFormat_rejected() {
        // WB-27-02
        assertInvalid("abc");
    }

    @Test
    void detail3_rowTooSmall_rejected() {
        // WB-27-03
        assertInvalid("-901:0");
    }

    @Test
    void detail4_rowTooLarge_rejected() {
        // WB-27-04
        assertInvalid("900:0");
    }

    @Test
    void detail5_columnTooSmall_rejected() {
        // WB-27-05
        assertInvalid("0:-1801");
    }

    @Test
    void detail6_columnTooLarge_rejected() {
        // WB-27-06
        assertInvalid("0:1800");
    }

    @Test
    void detail7_outsideWindow_emptyWithoutQuery() {
        // WB-27-07
        assertOutside("107:1066", 20, 102, 24, 110);
    }

    @Test
    void detail8_noObservation_empty() {
        // WB-27-08
        assertTrue(world("107:1066").isEmpty());
    }

    @Test
    void window1_inside_accepted() {
        // WB-28-01
        assertInside("107:1066", 8, 102, 24, 110);
    }

    @Test
    void window2_belowSouth_rejected() {
        // WB-28-02
        assertOutside("79:1066", 8, 102, 24, 110);
    }

    @Test
    void window3_aboveNorth_rejected() {
        // WB-28-03: khung kết thúc ở vĩ độ 24 nên hàng 240 đã nằm ngoài.
        assertOutside("240:1066", 8, 102, 24, 110);
    }

    @Test
    void window4_leftOfWest_rejected() {
        // WB-28-04
        assertOutside("107:1019", 8, 102, 24, 110);
    }

    @Test
    void window5_rightOfEast_rejected() {
        // WB-28-05
        assertOutside("107:1100", 8, 102, 24, 110);
    }

    @Test
    void window6_crosses180_westPart_accepted() {
        // WB-28-06: khung từ 170 qua kinh tuyến 180 tới -170.
        assertInside("107:1750", 8, 170, 24, -170);
    }

    @Test
    void window7_crosses180_eastPart_accepted() {
        // WB-28-07
        assertInside("107:-1750", 8, 170, 24, -170);
    }

    @Test
    void window8_crosses180_middle_rejected() {
        // WB-28-08
        assertOutside("107:0", 8, 170, 24, -170);
    }

    private void found(double latitude, double longitude) {
        Species species = new Species("Loài kiểm thử");
        ReflectionTestUtils.setField(species, "id", UUID.randomUUID());
        Submission submission = new Submission();
        submission.setConfirmedSpecies(species);
        submission.setCapturedAt(Instant.parse("2025-01-01T03:00:00Z"));
        SubmissionLocation location = new SubmissionLocation();
        location.setSubmission(submission);
        location.setLatitude(latitude);
        location.setLongitude(longitude);
        when(query(locations)).thenReturn(List.of(location));
    }

    private static List<SubmissionLocation> query(SubmissionLocationRepository repository) {
        return repository.findPublicMapLocations(any(), any(), any(), any(), any(), any(), any(),
                anyDouble(), anyDouble(), anyDouble(), anyDouble(), anyBoolean());
    }

    private Optional<MapRegionsResponse.Detail> world(String regionId) {
        return service.regionDetail(regionId, MapRegionFilter.of(null, null, null, null, null, null, null, null));
    }

    private Optional<MapRegionsResponse.Detail> inWindow(String id, double south, double west, double north, double east) {
        return service.regionDetail(id, MapRegionFilter.of(null, null, null, null, south, west, north, east));
    }

    // Ô nằm trong khung thì service mới hỏi database; đặt điểm giả ở giữa ô đó.
    private void assertInside(String id, double south, double west, double north, double east) {
        String[] parts = id.split(":");
        found(Integer.parseInt(parts[0]) / 10.0 + 0.05, Integer.parseInt(parts[1]) / 10.0 + 0.05);
        assertEquals(id, inWindow(id, south, west, north, east).orElseThrow().region().regionId());
    }

    private void assertOutside(String id, double south, double west, double north, double east) {
        assertTrue(inWindow(id, south, west, north, east).isEmpty());
        verifyNoInteractions(locations);
    }

    private void assertInvalid(String regionId) {
        var error = assertThrows(IllegalArgumentException.class, () -> world(regionId));
        assertEquals("Mã vùng bản đồ không hợp lệ.", error.getMessage());
        verifyNoInteractions(locations);
    }
}
