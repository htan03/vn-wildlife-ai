package org.vnwildlife.backend.map.dto;

import java.util.List;

// Dữ liệu Bản đồ thực địa cho app (REQ-22): chỉ có tâm ô và số lượt.
// Không có mã đóng góp, tên loài hay tọa độ thật (NFR-03).
public record MapDensityResponse(
        double cellSize,   // cạnh ô tính bằng độ (0.1), để app vẽ đúng kích thước ô
        List<Cell> cells   // chỉ gồm ô có ít nhất một ghi nhận
) {
    public record Cell(
            double latitude,   // vĩ độ TÂM ô
            double longitude,  // kinh độ TÂM ô
            long count         // số lượt ghi nhận trong ô
    ) {
    }
}
