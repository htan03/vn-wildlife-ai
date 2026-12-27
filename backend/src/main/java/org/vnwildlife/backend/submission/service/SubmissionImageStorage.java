package org.vnwildlife.backend.submission.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.vnwildlife.backend.media.ImageStore;
import org.vnwildlife.backend.media.LocalImageStorage;

@Component
public class SubmissionImageStorage extends LocalImageStorage {
    public SubmissionImageStorage(
            @Qualifier("submissionImageStore") ImageStore imageStore) {
        super(imageStore, "đóng góp");
    }
}
