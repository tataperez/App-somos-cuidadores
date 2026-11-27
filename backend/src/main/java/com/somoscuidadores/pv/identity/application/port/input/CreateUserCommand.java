package com.somoscuidadores.pv.identity.application.port.input;

import com.somoscuidadores.pv.identity.domain.model.Role;

public record CreateUserCommand(String email, String fullName, Role role, String initialPassword) {

    @Override
    public String toString() {
        return "CreateUserCommand[email=" + email + ", role=" + role + ", initialPassword=***]";
    }
}
