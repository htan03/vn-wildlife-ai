package org.vnwildlife.backend.user.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.vnwildlife.backend.media.LocalImageStorage;

@Component
public class AvatarImageStorage extends LocalImageStorage {
    public AvatarImageStorage(
            @Value("${app.users.avatar-directory:D:/Projects/vn-wildlife-ai/uploads/user-avatars}") String directory) {
        super(directory, "đại diện");
    }
}
