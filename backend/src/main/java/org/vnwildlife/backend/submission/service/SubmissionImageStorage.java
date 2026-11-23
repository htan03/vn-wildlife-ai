package org.vnwildlife.backend.submission.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.vnwildlife.backend.media.LocalImageStorage;

@Component
public class SubmissionImageStorage extends LocalImageStorage {
    public SubmissionImageStorage(
            @Value("${app.submissions.image-directory:D:/Projects/vn-wildlife-ai/uploads/submissions}") String directory) {
        super(directory, "đóng góp");
    }
}
