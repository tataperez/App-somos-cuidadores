package com.somoscuidadores.pv.identity.application.port.input;

import com.somoscuidadores.pv.identity.domain.model.Permission;
import com.somoscuidadores.pv.identity.domain.model.Role;
import com.somoscuidadores.pv.identity.domain.model.User;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record UserView(
        UUID id,
        String email,
        String fullName,
        Role role,
        UserStatus status,
        List<Permission> permissions,
        boolean locked,
        Instant lastLoginAt,
        Instant createdAt,
        /** Tiene una contraseña provisional puesta por la oficina: la app le pide cambiarla antes de seguir. */
        boolean mustChangePassword) {

    public static UserView from(User u, Instant now) {
        return new UserView(u.id(), u.email().value(), u.fullName(), u.role(), u.status(),
            u.role().permissions().stream().sorted().toList(), u.isLocked(now), u.lastLoginAt(), u.createdAt(),
            u.mustChangePassword());
    }
}
