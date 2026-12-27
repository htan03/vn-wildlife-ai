package org.vnwildlife.backend.submission.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;
import org.vnwildlife.backend.species.dto.SpeciesOption;
import org.vnwildlife.backend.submission.dto.CreateSubmissionRequest;
import org.vnwildlife.backend.submission.dto.SubmissionResponse;
import org.vnwildlife.backend.submission.dto.AdminSubmissionResponse;
import org.vnwildlife.backend.media.ImageStore.StoredImage;
import org.vnwildlife.backend.submission.SubmissionStatus;

import java.util.List;
import java.util.UUID;

public interface SubmissionService {

    record CreationResult(SubmissionResponse submission, boolean created) {}
    CreationResult createWithResult(UUID authenticatedUserId, CreateSubmissionRequest request, MultipartFile image);

    SubmissionResponse create(
            UUID authenticatedUserId,
            CreateSubmissionRequest request,
            MultipartFile image
    );

    Page<SubmissionResponse> getMySubmissions(
            UUID authenticatedUserId,
            Pageable pageable
    );

    SubmissionResponse getMySubmission(
            UUID authenticatedUserId,
            UUID submissionId
    );

    Page<SubmissionResponse> getPendingSubmissions(
            UUID authenticatedAdminId,
            Pageable pageable
    );


    // Hàng chờ cho API admin (/api/admin/submissions/pending): chỉ PENDING_REVIEW, mới gửi lên đầu.
    Page<AdminSubmissionResponse> getPendingAdminSubmissions(UUID authenticatedAdminId, Pageable pageable);

    // Trang web admin lọc theo trạng thái (tab Chờ xem xét / Đã duyệt / Đã từ chối).
    // Chờ xem xét: gửi trước xếp trước (xử lý theo thứ tự đến). Đã quyết định: quyết định mới nhất lên đầu.
    Page<AdminSubmissionResponse> getAdminSubmissions(UUID authenticatedAdminId, SubmissionStatus status, Pageable pageable);

    // Chi tiết một đóng góp bất kỳ trạng thái (kèm vị trí GPS, thông tin quyết định); không có -> 404.
    AdminSubmissionResponse getAdminSubmission(UUID authenticatedAdminId, UUID submissionId);
    // Ảnh gốc của đóng góp cho admin xem khi kiểm duyệt.
    StoredImage getAdminImage(UUID authenticatedAdminId, UUID submissionId);

    // Ô chọn Species Option: loài đang hoạt động, sắp theo tên.
    List<SpeciesOption> getSpeciesOptions(UUID authenticatedAdminId);

    // Duyệt: loài phải đang hoạt động, sai -> 400 (E402).
    // Đã duyệt đúng loài này -> trả kết quả cũ; đã có quyết định khác -> 409 (E403).
    // Tạo thông báo cho người gửi trong cùng transaction.
    AdminSubmissionResponse approve(UUID authenticatedAdminId, UUID submissionId, UUID confirmedSpeciesId);


    // Từ chối: lý do 5-500 ký tự sau khi bỏ khoảng trắng đầu/cuối, sai -> 400 (E401).
    // Đã từ chối đúng lý do này -> trả kết quả cũ; đã có quyết định khác -> 409 (E403).
    // Tạo thông báo cho người gửi trong cùng transaction.
    AdminSubmissionResponse reject(UUID authenticatedAdminId, UUID submissionId, String reason);

    StoredImage getMyImage(UUID authenticatedUserId, UUID submissionId);

}
