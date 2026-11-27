package com.somoscuidadores.pv.identity.application.port.input;

import com.somoscuidadores.pv.identity.domain.model.Role;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;

/** Campos opcionales: {@code null} = sin cambios. {@code newPassword} = restablecimiento por un administrador. */
public record UpdateUserCommand(String fullName, Role role, UserStatus status, String newPassword) {

    @Override
    public String toString() {
        return "UpdateUserCommand[fullName=" + fullName + ", role=" + role + ", status=" + status
            + ", newPassword=" + (newPassword == null ? "null" : "***") + "]";
    }
}
