package org.vnwildlife.backend.submission.repository;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.vnwildlife.backend.species.enums.ConservationStatus;
import org.vnwildlife.backend.species.enums.LocationVisibility;
import java.time.Instant;
import java.util.Collection;
import org.vnwildlife.backend.submission.SubmissionStatus;
import org.vnwildlife.backend.submission.entity.SubmissionLocation;

import java.util.List;
import java.util.UUID;

public interface SubmissionLocationRepository extends JpaRepository<SubmissionLocation, UUID> {

    // Hai bản đồ: vị trí của các đóng góp ở một trạng thái, tải sẵn đóng góp + người gửi + loài xác nhận (tránh N+1).
    // Đóng góp không có GPS thì không có dòng trong bảng này, nên tự động không xuất hiện.
    @EntityGraph(attributePaths = {"submission", "submission.user", "submission.confirmedSpecies"})
    List<SubmissionLocation> findBySubmission_Status(SubmissionStatus status);

    // Lọc tại DB trước khi tổng hợp; khung đầu vào đã được nới tới biên ô lưới.
    @Query("""
            select l from SubmissionLocation l
            join fetch l.submission s
            join fetch s.confirmedSpecies species
            where s.status = :status
              and species.active = true and species.locationVisibility = :visibility
              and species.conservationStatus not in :threatened
              and species.id = coalesce(:speciesId, species.id)
              and s.user.id = coalesce(:ownerId, s.user.id)
              and s.capturedAt >= coalesce(:fromTime, s.capturedAt)
              and s.capturedAt < :toTime
              and l.latitude between :south and :north
              and ((:wrap = false and l.longitude between :west and :east)
                   or (:wrap = true and (l.longitude >= :west or l.longitude <= :east)))
            """)
    List<SubmissionLocation> findPublicMapLocations(
            @Param("status") SubmissionStatus status, @Param("visibility") LocationVisibility visibility,
            @Param("threatened") Collection<ConservationStatus> threatened,
            @Param("speciesId") UUID speciesId, @Param("ownerId") UUID ownerId,
            @Param("fromTime") Instant fromTime, @Param("toTime") Instant toTime,
            @Param("south") double south, @Param("west") double west,
            @Param("north") double north, @Param("east") double east, @Param("wrap") boolean wrap);

    // Bản đồ nội bộ khi admin chọn một loài trong bộ lọc (REQ-28).
    @EntityGraph(attributePaths = {"submission", "submission.user", "submission.confirmedSpecies"})
    List<SubmissionLocation> findBySubmission_StatusAndSubmission_ConfirmedSpecies_Id(
            SubmissionStatus status, UUID speciesId);
}
