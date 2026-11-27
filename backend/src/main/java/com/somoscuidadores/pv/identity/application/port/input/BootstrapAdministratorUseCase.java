package com.somoscuidadores.pv.identity.application.port.input;

/** Alta del primer administrador al arrancar, solo si la base de datos no tiene ningún usuario. */
public interface BootstrapAdministratorUseCase {

    /** @return {@code true} si lo ha creado; {@code false} si ya existían usuarios. */
    boolean bootstrapAdministrator(String email, String fullName, String password);
}
