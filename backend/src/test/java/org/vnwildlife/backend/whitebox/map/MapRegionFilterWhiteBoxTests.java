package org.vnwildlife.backend.whitebox.map;

import org.junit.jupiter.api.Test;
import org.vnwildlife.backend.map.dto.MapRegionFilter;

import java.time.Instant;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

// Kiểm thử đường đi của MapRegionFilter.of (WB-25) và Bounds.of (WB-26).
class MapRegionFilterWhiteBoxTests {
    private static final LocalDate FROM = LocalDate.of(2025, 1, 1);
    private static final LocalDate TO = LocalDate.of(2025, 1, 31);
    private static final String YEAR = "Ngày lọc phải có năm từ 1 đến 9999.";
    private static final String ORDER = "Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.";
    private static final String BOUNDS = "Khung nhìn cần đủ south, west, north, east và có diện tích hợp lệ.";

    @Test
    void date1_bothValid_convertsToVietnamTime() {
        // WB-25-01: 0 giờ Việt Nam là 17 giờ UTC hôm trước; ngày cuối được tính trọn ngày.
        var filter = dates(FROM, TO);
        assertEquals(Instant.parse("2024-12-31T17:00:00Z"), filter.fromInclusive());
        assertEquals(Instant.parse("2025-01-31T17:00:00Z"), filter.toExclusive());
    }

    @Test
    void date2_noFrom_leavesStartOpen() {
        // WB-25-02
        assertNull(dates(null, TO).fromInclusive());
    }

    @Test
    void date3_fromYearZero_rejected() {
        // WB-25-03
        assertDateError(YEAR, LocalDate.of(0, 12, 31), TO);
    }

    @Test
    void date4_fromYear10000_rejected() {
        // WB-25-04
        assertDateError(YEAR, LocalDate.of(10000, 1, 1), null);
    }

    @Test
    void date5_noTo_leavesEndOpen() {
        // WB-25-05
        assertNull(dates(FROM, null).toExclusive());
    }

    @Test
    void date6_toYearZero_rejected() {
        // WB-25-06
        assertDateError(YEAR, null, LocalDate.of(0, 12, 31));
    }

    @Test
    void date7_toYear10000_rejected() {
        // WB-25-07
        assertDateError(YEAR, FROM, LocalDate.of(10000, 1, 1));
    }

    @Test
    void date8_fromAfterTo_rejected() {
        // WB-25-08
        assertDateError(ORDER, TO, FROM);
    }

    @Test
    void bounds01_valid_kept() {
        // WB-26-01
        assertEquals(new MapRegionFilter.Bounds(8, 102, 24, 110), bounds(8.0, 102.0, 24.0, 110.0));
    }

    @Test
    void bounds02_allMissing_wholeWorld() {
        // WB-26-02
        assertEquals(new MapRegionFilter.Bounds(-90, -180, 90, 180), bounds(null, null, null, null));
    }

    @Test
    void bounds03_onlySouthMissing_rejected() {
        // WB-26-03
        assertBoundsError(null, 102.0, 24.0, 110.0);
    }

    @Test
    void bounds04_southAndWestMissing_rejected() {
        // WB-26-04
        assertBoundsError(null, null, 24.0, 110.0);
    }

    @Test
    void bounds05_onlyEastGiven_rejected() {
        // WB-26-05
        assertBoundsError(null, null, null, 110.0);
    }

    @Test
    void bounds06_southOutOfRange_rejected() {
        // WB-26-06
        assertBoundsError(-90.1, 102.0, 24.0, 110.0);
    }

    @Test
    void bounds07_northOutOfRange_rejected() {
        // WB-26-07
        assertBoundsError(8.0, 102.0, 90.1, 110.0);
    }

    @Test
    void bounds08_westOutOfRange_rejected() {
        // WB-26-08
        assertBoundsError(8.0, -180.1, 24.0, 110.0);
    }

    @Test
    void bounds09_eastOutOfRange_rejected() {
        // WB-26-09
        assertBoundsError(8.0, 102.0, 24.0, 180.1);
    }

    @Test
    void bounds10_noHeight_rejected() {
        // WB-26-10
        assertBoundsError(8.0, 102.0, 8.0, 110.0);
    }

    @Test
    void bounds11_noWidth_rejected() {
        // WB-26-11
        assertBoundsError(8.0, 102.0, 24.0, 102.0);
    }

    @Test
    void bounds12_from180ToMinus180_rejected() {
        // WB-26-12: 180 và -180 là cùng một kinh tuyến nên khung không có bề rộng.
        assertBoundsError(8.0, 180.0, 24.0, -180.0);
    }

    @Test
    void bounds13_from180ToOther_kept() {
        // WB-26-13: khung đi qua kinh tuyến 180 độ vẫn hợp lệ.
        assertEquals(new MapRegionFilter.Bounds(8, 180, 24, -170), bounds(8.0, 180.0, 24.0, -170.0));
    }

    @Test
    void bounds14_notANumber_rejected() {
        // WB-26-14: ca bổ sung ngoài đường cơ sở.
        assertBoundsError(Double.NaN, 102.0, 24.0, 110.0);
    }

    private static MapRegionFilter dates(LocalDate from, LocalDate to) {
        return MapRegionFilter.of(null, from, to, null, null, null, null, null);
    }

    private static MapRegionFilter.Bounds bounds(Double south, Double west, Double north, Double east) {
        return MapRegionFilter.of(null, null, null, null, south, west, north, east).bounds();
    }

    private static void assertDateError(String message, LocalDate from, LocalDate to) {
        assertEquals(message, assertThrows(IllegalArgumentException.class, () -> dates(from, to)).getMessage());
    }

    private static void assertBoundsError(Double south, Double west, Double north, Double east) {
        assertEquals(BOUNDS, assertThrows(IllegalArgumentException.class,
                () -> bounds(south, west, north, east)).getMessage());
    }
}
