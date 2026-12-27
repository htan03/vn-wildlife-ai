package org.vnwildlife.backend.user.service;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.vnwildlife.backend.media.ImageStore;
import org.vnwildlife.backend.media.LocalImageStorage;

@Component
public class AvatarImageStorage extends LocalImageStorage {
    public AvatarImageStorage(
            @Qualifier("avatarStore") ImageStore imageStore) {
        super(imageStore, "đại diện");
    }
}
