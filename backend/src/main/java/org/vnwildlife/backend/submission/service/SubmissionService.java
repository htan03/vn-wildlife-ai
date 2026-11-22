package org.vnwildlife.backend.submission.service;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;
import org.vnwildlife.backend.submission.dto.CreateSubmissionRequest;
import org.vnwildlife.backend.submission.dto.SubmissionResponse;
import org.vnwildlife.backend.submission.dto.AdminSubmissionResponse;
import org.springframework.core.io.Resource;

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

    Page<AdminSubmissionResponse> getPendingAdminSubmissions(UUID authenticatedAdminId, Pageable pageable);
    AdminSubmissionResponse getAdminSubmission(UUID authenticatedAdminId, UUID submissionId);
    Resource getMyImage(UUID authenticatedUserId, UUID submissionId);
    Resource getAdminImage(UUID authenticatedAdminId, UUID submissionId);
}
