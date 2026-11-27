package com.somoscuidadores.pv.identity.application.port.input;

/** Cambio de la propia contraseña. Cierra todas las sesiones del usuario. */
public interface ChangeOwnPasswordUseCase {

    void changePassword(Actor actor, String currentPassword, String newPassword);
}
