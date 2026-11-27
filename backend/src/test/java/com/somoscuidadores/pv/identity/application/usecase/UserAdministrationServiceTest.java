package com.somoscuidadores.pv.identity.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.identity.application.port.input.Actor;
import com.somoscuidadores.pv.identity.application.port.input.CreateUserCommand;
import com.somoscuidadores.pv.identity.application.port.input.UpdateUserCommand;
import com.somoscuidadores.pv.identity.application.port.input.UserView;
import com.somoscuidadores.pv.identity.domain.exception.EmailAlreadyRegisteredException;
import com.somoscuidadores.pv.identity.domain.exception.LastAdministratorException;
import com.somoscuidadores.pv.identity.domain.exception.SelfModificationException;
import com.somoscuidadores.pv.identity.domain.exception.UserNotFoundException;
import com.somoscuidadores.pv.identity.domain.model.EmailAddress;
import com.somoscuidadores.pv.identity.domain.model.Role;
import com.somoscuidadores.pv.identity.domain.model.User;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UserAdministrationServiceTest {

    static final String PWD = "contraseña inicial 1";

    Fakes.Users users;
    Fakes.Tokens tokens;
    Fakes.Audit audit;
    Fakes.MutableClock clock;
    UserAdministrationService service;
    AuthService auth;
    User admin;
    Actor adminActor;

    @BeforeEach
    void setUp() {
        users = new Fakes.Users();
        tokens = new Fakes.Tokens();
        audit = new Fakes.Audit();
        clock = new Fakes.MutableClock(Instant.parse("2026-11-26T09:00:00Z"));
        Fakes.Hasher hasher = new Fakes.Hasher();
        service = new UserAdministrationService(users, tokens, hasher, audit, clock);
        auth = new AuthService(users, tokens, hasher, new Fakes.Issuer(), audit, clock, Duration.ofDays(14));
        admin = users.save(User.create(new EmailAddress("admin@example.com"), "Admin", hasher.hash(PWD),
            Role.ADMINISTRADOR, clock.instant()));
        adminActor = new Actor(admin.id(), "admin@example.com", "10.0.0.1");
    }

    UserView createWorker() {
        return service.create(new CreateUserCommand("Luis@Example.com", "Luis", Role.TRABAJADOR, PWD), adminActor);
    }

    @Test
    void createsUserNormalizingEmailAndAudits() {
        UserView v = createWorker();
        assertThat(v.email()).isEqualTo("luis@example.com");
        assertThat(v.status()).isEqualTo(UserStatus.ACTIVO);
        assertThat(audit.events).singleElement().satisfies(e -> {
            assertThat(e.action()).isEqualTo("USUARIO_CREADO");
            assertThat(e.actorUserId()).isEqualTo(admin.id());
            assertThat(e.changes()).doesNotContainKey("password").containsEntry("rol", "TRABAJADOR");
        });
    }

    @Test
    void rejectsDuplicateEmailWeakPasswordAndMissingRole() {
        createWorker();
        assertThatThrownBy(createWorkerCall()).isInstanceOf(EmailAlreadyRegisteredException.class);
        assertThatThrownBy(() -> service.create(
            new CreateUserCommand("eva@example.com", "Eva", Role.TRABAJADOR, "corta"), adminActor))
            .isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> service.create(
            new CreateUserCommand("eva@example.com", "Eva", null, PWD), adminActor))
            .isInstanceOf(InvalidInputException.class);
    }

    private org.assertj.core.api.ThrowableAssert.ThrowingCallable createWorkerCall() {
        return this::createWorker;
    }

    @Test
    void changingRoleOrStatusClosesTheUsersSessionsAndAuditsDiff() {
        UserView luis = createWorker();
        auth.login("luis@example.com", PWD, "10.0.0.2");

        UserView updated = service.update(luis.id(),
            new UpdateUserCommand(null, Role.COORDINADOR, null, null), adminActor);

        assertThat(updated.role()).isEqualTo(Role.COORDINADOR);
        assertThat(tokens.active()).isZero();
        assertThat(audit.events).last().satisfies(e -> {
            assertThat(e.action()).isEqualTo("USUARIO_MODIFICADO");
            assertThat(e.changes()).containsEntry("rol", Map.of("antes", "TRABAJADOR", "despues", "COORDINADOR"));
        });
    }

    @Test
    void renamingDoesNotCloseSessionsAndNoChangeIsNotAudited() {
        UserView luis = createWorker();
        auth.login("luis@example.com", PWD, "10.0.0.2");
        int before = audit.events.size();

        service.update(luis.id(), new UpdateUserCommand("Luis", null, null, null), adminActor);
        assertThat(audit.events).hasSize(before);

        service.update(luis.id(), new UpdateUserCommand("Luis García", null, null, null), adminActor);
        assertThat(tokens.active()).isEqualTo(1);
    }

    @Test
    void adminCannotChangeOwnRoleOrDisableThemselves() {
        assertThatThrownBy(() -> service.update(admin.id(),
            new UpdateUserCommand(null, Role.COORDINADOR, null, null), adminActor))
            .isInstanceOf(SelfModificationException.class);
        assertThatThrownBy(() -> service.update(admin.id(),
            new UpdateUserCommand(null, null, UserStatus.DESACTIVADO, null), adminActor))
            .isInstanceOf(SelfModificationException.class);
    }

    @Test
    void theLastActiveAdministratorCannotBeDemotedOrDisabled() {
        UserView second = service.create(
            new CreateUserCommand("jefa@example.com", "Jefa", Role.ADMINISTRADOR, PWD), adminActor);
        Actor secondActor = new Actor(second.id(), "jefa@example.com", "10.0.0.3");

        // Con dos administradores activos, uno puede degradar al otro
        service.update(admin.id(), new UpdateUserCommand(null, Role.COORDINADOR, null, null), secondActor);

        // Ahora "second" es el único: no se le puede desactivar ni degradar (la regla vive en el caso de uso,
        // el permiso para llamarlo se comprueba en el controlador)
        assertThatThrownBy(() -> service.update(second.id(),
            new UpdateUserCommand(null, null, UserStatus.DESACTIVADO, null), adminActor))
            .isInstanceOf(LastAdministratorException.class);
        assertThatThrownBy(() -> service.update(second.id(),
            new UpdateUserCommand(null, Role.TRABAJADOR, null, null), adminActor))
            .isInstanceOf(LastAdministratorException.class);
        assertThat(users.findById(second.id()).orElseThrow().isActiveAdministrator()).isTrue();
    }

    @Test
    void adminPasswordResetEnforcesPolicyAndClosesSessions() {
        UserView luis = createWorker();
        auth.login("luis@example.com", PWD, "10.0.0.2");
        assertThatThrownBy(() -> service.update(luis.id(), new UpdateUserCommand(null, null, null, "corta"),
            adminActor)).isInstanceOf(InvalidInputException.class);

        service.update(luis.id(), new UpdateUserCommand(null, null, null, "restablecida 2026!"), adminActor);
        assertThat(tokens.active()).isZero();
        assertThat(audit.events).last().satisfies(e -> assertThat(e.changes()).containsEntry("contrasena", "restablecida"));
    }

    @Test
    void updatingUnknownUserFails() {
        assertThatThrownBy(() -> service.update(UUID.randomUUID(),
            new UpdateUserCommand("X", null, null, null), adminActor)).isInstanceOf(UserNotFoundException.class);
    }

    @Test
    void bootstrapCreatesAdministratorOnlyWhenNoUsersExist() {
        assertThat(service.bootstrapAdministrator("nuevo@example.com", "Nuevo", PWD)).isFalse();

        Fakes.Users empty = new Fakes.Users();
        UserAdministrationService fresh = new UserAdministrationService(empty, tokens, new Fakes.Hasher(), audit, clock);
        assertThat(fresh.bootstrapAdministrator("nuevo@example.com", "Nuevo", PWD)).isTrue();
        assertThat(empty.byId.values()).singleElement().satisfies(u -> {
            assertThat(u.role()).isEqualTo(Role.ADMINISTRADOR);
            assertThat(u.passwordHash()).isNotEqualTo(PWD);
        });
    }
}
