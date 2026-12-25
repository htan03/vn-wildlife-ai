package org.vnwildlife.backend.dashboard.service;

import org.vnwildlife.backend.dashboard.dto.DashboardResponse;

public interface DashboardService {

    // Số liệu tính tại thời điểm mở trang Tổng quan
    DashboardResponse getOverview();
}
