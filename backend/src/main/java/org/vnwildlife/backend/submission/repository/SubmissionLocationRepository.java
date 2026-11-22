package org.vnwildlife.backend.submission.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.vnwildlife.backend.submission.entity.SubmissionLocation;
import java.util.UUID;

public interface SubmissionLocationRepository extends JpaRepository<SubmissionLocation, UUID> {
}
