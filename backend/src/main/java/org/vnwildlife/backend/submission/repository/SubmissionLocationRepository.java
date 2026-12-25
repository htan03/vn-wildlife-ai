package org.vnwildlife.backend.submission.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.SubmissionLocation;

import java.util.List;
import java.util.UUID;

public interface SubmissionLocationRepository extends JpaRepository<SubmissionLocation, UUID> {

    // Hai bản đồ: vị trí của các đóng góp ở một trạng thái, tải sẵn đóng góp + người gửi + loài xác nhận (tránh N+1).
    // Đóng góp không có GPS thì không có dòng trong bảng này, nên tự động không xuất hiện.
    @EntityGraph(attributePaths = {"submission", "submission.user", "submission.confirmedSpecies"})
    List<SubmissionLocation> findBySubmission_Status(SubmissionStatus status);

    // Bản đồ nội bộ khi admin chọn một loài trong bộ lọc (REQ-28).
    @EntityGraph(attributePaths = {"submission", "submission.user", "submission.confirmedSpecies"})
    List<SubmissionLocation> findBySubmission_StatusAndSubmission_ConfirmedSpecies_Id(
            SubmissionStatus status, UUID speciesId);
}
