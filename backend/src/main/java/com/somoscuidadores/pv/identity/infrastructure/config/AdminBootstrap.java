package com.somoscuidadores.pv.identity.infrastructure.config;

import com.somoscuidadores.pv.identity.application.port.input.BootstrapAdministratorUseCase;
import com.somoscuidadores.pv.shared.domain.exception.DomainException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/**
 * Crea el primer ADMINISTRADOR desde variables de entorno ({@code BOOTSTRAP_ADMIN_EMAIL},
 * {@code BOOTSTRAP_ADMIN_PASSWORD}) cuando la tabla de usuarios está vacía. Ninguna contraseña se
 * versiona en migraciones. Tras el primer arranque conviene retirar la variable de la contraseña.
 */
@Component
class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);

    private final BootstrapAdministratorUseCase bootstrap;
    private final String email;
    private final String name;
    private final String password;

    AdminBootstrap(BootstrapAdministratorUseCase bootstrap,
                   @Value("${app.bootstrap.admin.email:}") String email,
                   @Value("${app.bootstrap.admin.name:Administrador}") String name,
                   @Value("${app.bootstrap.admin.password:}") String password) {
        this.bootstrap = bootstrap;
        this.email = email;
        this.name = name;
        this.password = password;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (email.isBlank() || password.isBlank()) {
            log.debug("Sin BOOTSTRAP_ADMIN_EMAIL/PASSWORD: no se crea administrador inicial");
            return;
        }
        if (password.startsWith("CHANGE_ME")) {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_PASSWORD conserva el valor de ejemplo: define una propia");
        }
        try {
            if (bootstrap.bootstrapAdministrator(email, name, password)) {
                log.info("Administrador inicial creado: {}", email);
            }
        } catch (DomainException e) {
            throw new IllegalStateException("BOOTSTRAP_ADMIN_EMAIL/PASSWORD no válidos: " + e.getMessage(), e);
        }
    }
}
