package com.somoscuidadores.pv.identity.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.identity.application.port.input.BootstrapAdministratorUseCase;
import com.somoscuidadores.pv.identity.application.port.input.CreateUserCommand;
import com.somoscuidadores.pv.identity.application.port.input.ManageUsersUseCase;
import com.somoscuidadores.pv.identity.application.port.input.UpdateUserCommand;
import com.somoscuidadores.pv.identity.application.port.input.UserView;
import com.somoscuidadores.pv.identity.application.port.output.PasswordHasher;
import com.somoscuidadores.pv.identity.application.port.output.RefreshTokenRepository;
import com.somoscuidadores.pv.identity.application.port.output.UserRepository;
import com.somoscuidadores.pv.identity.domain.exception.EmailAlreadyRegisteredException;
import com.somoscuidadores.pv.identity.domain.exception.LastAdministratorException;
import com.somoscuidadores.pv.identity.domain.exception.SelfModificationException;
import com.somoscuidadores.pv.identity.domain.exception.UserNotFoundException;
import com.somoscuidadores.pv.identity.domain.model.EmailAddress;
import com.somoscuidadores.pv.identity.domain.model.PasswordPolicy;
import com.somoscuidadores.pv.identity.domain.model.RevokeReason;
import com.somoscuidadores.pv.identity.domain.model.Role;
import com.somoscuidadores.pv.identity.domain.model.User;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserAdministrationService implements ManageUsersUseCase, BootstrapAdministratorUseCase {

    private static final String ENTITY = "USUARIO";

    private final UserRepository users;
    private final RefreshTokenRepository tokens;
    private final PasswordHasher hasher;
    private final RecordAuditEventUseCase audit;
    private final Clock clock;

    public UserAdministrationService(UserRepository users, RefreshTokenRepository tokens, PasswordHasher hasher,
                                     RecordAuditEventUseCase audit, Clock clock) {
        this.users = users;
        this.tokens = tokens;
        this.hasher = hasher;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserView> list() {
        Instant now = clock.instant();
        return users.findAllOrderByName().stream().map(u -> UserView.from(u, now)).toList();
    }

    @Override
    @Transactional
    public UserView create(CreateUserCommand c, Actor actor) {
        Instant now = clock.instant();
        EmailAddress email = new EmailAddress(c.email());
        if (c.role() == null) {
            throw new InvalidInputException("rol-obligatorio", "El rol es obligatorio.");
        }
        if (users.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException();
        }
        PasswordPolicy.validate(c.initialPassword(), email);
        User created = users.save(User.createWithInitialPassword(email, c.fullName(), hasher.hash(c.initialPassword()),
            c.role(), now));
        audit.record(new AuditEvent(actor.userId(), actor.email(), "USUARIO_CREADO", ENTITY, created.id().toString(),
            Map.of("email", email.value(), "nombre", created.fullName(), "rol", created.role().name()),
            actor.ipAddress()));
        return UserView.from(created, now);
    }

    @Override
    @Transactional
    public UserView changeEmail(UUID userId, String newEmail, Actor actor) {
        Instant now = clock.instant();
        User user = users.findByIdForUpdate(userId).orElseThrow(UserNotFoundException::new);
        EmailAddress email = new EmailAddress(newEmail);
        if (email.equals(user.email())) {
            return UserView.from(user, now);
        }
        if (users.existsByEmail(email)) {
            throw new EmailAlreadyRegisteredException();
        }
        String previous = user.email().value();
        user.changeEmail(email);
        User saved = users.save(user);
        audit.record(new AuditEvent(actor.userId(), actor.email(), "USUARIO_CORREO_CAMBIADO", ENTITY,
            saved.id().toString(), Map.of("email", diff(previous, email.value())), actor.ipAddress()));
        return UserView.from(saved, now);
    }

    @Override
    @Transactional
    public UserView update(UUID userId, UpdateUserCommand c, Actor actor) {
        Instant now = clock.instant();
        User user = users.findByIdForUpdate(userId).orElseThrow(UserNotFoundException::new);
        boolean self = user.id().equals(actor.userId());
        boolean roleChanges = c.role() != null && c.role() != user.role();
        boolean statusChanges = c.status() != null && c.status() != user.status();
        if (self && (roleChanges || statusChanges)) {
            throw new SelfModificationException();
        }

        Role newRole = roleChanges ? c.role() : user.role();
        UserStatus newStatus = statusChanges ? c.status() : user.status();
        boolean stopsBeingActiveAdmin = user.isActiveAdministrator()
            && (newRole != Role.ADMINISTRADOR || newStatus != UserStatus.ACTIVO);
        if (stopsBeingActiveAdmin && users.lockAndCountActiveAdministrators() <= 1) {
            throw new LastAdministratorException();
        }
        if (c.newPassword() != null) {
            PasswordPolicy.validate(c.newPassword(), user.email());
        }

        Map<String, Object> changes = new LinkedHashMap<>();
        if (c.fullName() != null && !c.fullName().strip().equals(user.fullName())) {
            changes.put("nombre", diff(user.fullName(), c.fullName().strip()));
            user.rename(c.fullName());
        }
        if (roleChanges) {
            changes.put("rol", diff(user.role().name(), c.role().name()));
            user.changeRole(c.role());
        }
        if (statusChanges) {
            changes.put("estado", diff(user.status().name(), c.status().name()));
            user.changeStatus(c.status());
        }
        if (c.newPassword() != null) {
            user.setProvisionalPassword(hasher.hash(c.newPassword()), now);
            changes.put("contrasena", "restablecida");
        }
        if (changes.isEmpty()) {
            return UserView.from(user, now);
        }

        User saved = users.save(user);
        if (roleChanges || statusChanges || c.newPassword() != null) {
            tokens.revokeAllForUser(saved.id(), RevokeReason.CAMBIO_CUENTA, now);
        }
        audit.record(new AuditEvent(actor.userId(), actor.email(), "USUARIO_MODIFICADO", ENTITY,
            saved.id().toString(), changes, actor.ipAddress()));
        return UserView.from(saved, now);
    }

    @Override
    @Transactional
    public boolean bootstrapAdministrator(String rawEmail, String fullName, String rawPassword) {
        if (users.existsAny()) {
            return false;
        }
        EmailAddress email = new EmailAddress(rawEmail);
        PasswordPolicy.validate(rawPassword, email);
        User admin = users.save(User.create(email, fullName, hasher.hash(rawPassword), Role.ADMINISTRADOR,
            clock.instant()));
        audit.record(new AuditEvent(null, "sistema", "USUARIO_CREADO", ENTITY, admin.id().toString(),
            Map.of("email", email.value(), "rol", Role.ADMINISTRADOR.name(), "origen", "arranque"), null));
        return true;
    }

    private static Map<String, Object> diff(Object oldValue, Object newValue) {
        return Map.of("antes", Objects.toString(oldValue), "despues", Objects.toString(newValue));
    }
}
