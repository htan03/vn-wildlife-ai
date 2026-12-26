package org.vnwildlife.backend.submission.dto;

import org.vnwildlife.backend.submission.SubmissionStatus;

import java.time.Instant;
import java.util.UUID;

public record SubmissionResponse(
        UUID id,
        UUID clientSubmissionId,
        String modelVersion,
        UUID predictedSpeciesId,
        String predictedSpeciesName,
        Double confidence,
        UUID confirmedSpeciesId,
        String confirmedSpeciesName,
        SubmissionStatus status,
        Instant capturedAt,
        Instant submittedAt,
        String imageUrl,
        String rejectionReason
) {
}
