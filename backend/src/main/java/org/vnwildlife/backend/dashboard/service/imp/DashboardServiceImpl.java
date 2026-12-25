package org.vnwildlife.backend.dashboard.service.imp;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.vnwildlife.backend.dashboard.dto.DashboardResponse;
import org.vnwildlife.backend.dashboard.dto.PendingSubmissionRow;
import org.vnwildlife.backend.dashboard.service.DashboardService;
import org.vnwildlife.backend.species.repository.SpeciesRepository;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.repository.SubmissionRepository;
import org.vnwildlife.backend.user.repository.UserRepository;

import java.util.List;

@Service
public class DashboardServiceImpl implements DashboardService {
    private final SubmissionRepository submissionRepository;
    private final SpeciesRepository speciesRepository;
    private final UserRepository userRepository;

    public DashboardServiceImpl(SubmissionRepository submissionRepository,
                                SpeciesRepository speciesRepository,
                                UserRepository userRepository) {
        this.submissionRepository = submissionRepository;
        this.speciesRepository = speciesRepository;
        this.userRepository = userRepository;
    }

    // Hàm gọi: AdminPageController, GET /admin/dashboard
    @Override
    @Transactional(readOnly = true)
    public DashboardResponse getOverview() {
        // Việc 1: 10 đóng góp chờ duyệt mới gửi nhất, đổi từng cái thành một dòng của bảng
        List<PendingSubmissionRow> rows = submissionRepository
                .findTop10ByStatusOrderBySubmittedAtDescIdDesc(SubmissionStatus.PENDING_REVIEW)
                .stream()
                .map(PendingSubmissionRow::from)
                .toList();

        // Việc 2: đếm cho 4 thẻ số liệu rồi gói tất cả lại
        return new DashboardResponse(
                submissionRepository.countByStatus(SubmissionStatus.PENDING_REVIEW),
                submissionRepository.countByStatus(SubmissionStatus.APPROVED),
                speciesRepository.count(), // gồm cả loài ngừng hiển thị
                userRepository.count(),    // gồm cả tài khoản bị khóa
                rows
        );
    }
}
