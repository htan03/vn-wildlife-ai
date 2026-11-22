package org.vnwildlife.backend.auth;

import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.userdetails.User;

import java.util.UUID;

public class UserPrincipal extends User {
    private final UUID id;

    public UserPrincipal(org.vnwildlife.backend.user.entity.User user) {
        super(user.getEmail(), user.getPasswordHash(),
                AuthorityUtils.createAuthorityList("ROLE_" + user.getRole().name()));
        this.id = user.getId();
    }

    public UUID getId() {
        return id;
    }
}
