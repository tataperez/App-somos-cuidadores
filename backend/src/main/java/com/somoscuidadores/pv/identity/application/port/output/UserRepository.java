package com.somoscuidadores.pv.identity.application.port.output;

import com.somoscuidadores.pv.identity.domain.model.EmailAddress;
import com.somoscuidadores.pv.identity.domain.model.User;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserRepository {

    Optional<User> findById(UUID id);

    /** Bloquea la fila (SELECT ... FOR UPDATE) para actualizar contadores sin carreras. */
    Optional<User> findByIdForUpdate(UUID id);

    Optional<User> findByEmailForUpdate(EmailAddress email);

    boolean existsByEmail(EmailAddress email);

    boolean existsAny();

    List<User> findAllOrderByName();

    /** Bloquea y cuenta los administradores activos (evita quedarse sin ninguno por operaciones concurrentes). */
    long lockAndCountActiveAdministrators();

    User save(User user);
}
