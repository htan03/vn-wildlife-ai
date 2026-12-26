package org.vnwildlife.backend.map.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

public record MapRegionFilter(UUID speciesId, Instant fromInclusive, Instant toExclusive,
                              UUID ownerId, Bounds bounds) {
    private static final ZoneId OBSERVATION_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    public static MapRegionFilter of(UUID speciesId, LocalDate fromDate, LocalDate toDate,
                                     UUID ownerId, Double south, Double west, Double north, Double east) {
        if ((fromDate != null && (fromDate.getYear() < 1 || fromDate.getYear() > 9999))
                || (toDate != null && (toDate.getYear() < 1 || toDate.getYear() > 9999))) {
            throw new IllegalArgumentException("Ngày lọc phải có năm từ 1 đến 9999.");
        }
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new IllegalArgumentException("Ngày bắt đầu phải trước hoặc bằng ngày kết thúc.");
        }
        var from = fromDate == null ? null : fromDate.atStartOfDay(OBSERVATION_ZONE).toInstant();
        var to = toDate == null ? null : toDate.plusDays(1).atStartOfDay(OBSERVATION_ZONE).toInstant();
        return new MapRegionFilter(speciesId, from, to, ownerId, Bounds.of(south, west, north, east));
    }

    public record Bounds(double south, double west, double north, double east) {
        private static Bounds of(Double south, Double west, Double north, Double east) {
            if (south == null && west == null && north == null && east == null) {
                return new Bounds(-90, -180, 90, 180);
            }
            if (!valid(south, 90) || !valid(north, 90) || !valid(west, 180) || !valid(east, 180)
                    || south >= north || west.doubleValue() == east.doubleValue() || (west == 180 && east == -180)) {
                throw new IllegalArgumentException("Khung nhìn cần đủ south, west, north, east và có diện tích hợp lệ.");
            }
            return new Bounds(south, west, north, east);
        }

        private static boolean valid(Double value, double limit) {
            return value != null && Double.isFinite(value) && Math.abs(value) <= limit;
        }
    }
}
