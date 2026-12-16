package com.somoscuidadores.pv.identity.application.port.input;

import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.util.List;
import java.util.UUID;

/** Gestión de usuarios (permiso USUARIOS_GESTIONAR). */
public interface ManageUsersUseCase {

    List<UserView> list();

    UserView create(CreateUserCommand command, Actor actor);

    UserView update(UUID userId, UpdateUserCommand command, Actor actor);

    /**
     * Cambia el correo (y por tanto el usuario para entrar). Sin cambios si ya es ese correo; error si lo usa otra
     * cuenta. Las sesiones abiertas se mantienen.
     */
    UserView changeEmail(UUID userId, String newEmail, Actor actor);
}
