package com.somoscuidadores.pv.identity.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.identity.application.port.input.Actor;
import com.somoscuidadores.pv.identity.application.port.input.AuthSession;
import com.somoscuidadores.pv.identity.domain.exception.InvalidCredentialsException;
import com.somoscuidadores.pv.identity.domain.exception.InvalidSessionException;
import com.somoscuidadores.pv.identity.domain.exception.WrongCurrentPasswordException;
import com.somoscuidadores.pv.identity.domain.model.EmailAddress;
import com.somoscuidadores.pv.identity.domain.model.LoginPolicy;
import com.somoscuidadores.pv.identity.domain.model.RevokeReason;
import com.somoscuidadores.pv.identity.domain.model.Role;
import com.somoscuidadores.pv.identity.domain.model.User;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AuthServiceTest {

    static final String PASSWORD = "contraseña segura 1";
    static final String IP = "10.0.0.1";

    Fakes.Users users;
    Fakes.Tokens tokens;
    Fakes.Hasher hasher;
    Fakes.Audit audit;
    Fakes.MutableClock clock;
    AuthService service;
    User ana;

    @BeforeEach
    void setUp() {
        users = new Fakes.Users();
        tokens = new Fakes.Tokens();
        hasher = new Fakes.Hasher();
        audit = new Fakes.Audit();
        clock = new Fakes.MutableClock(Instant.parse("2026-11-26T09:00:00Z"));
        service = new AuthService(users, tokens, hasher, new Fakes.Issuer(), audit, clock, Duration.ofDays(14));
        ana = users.save(User.create(new EmailAddress("ana@example.com"), "Ana", hasher.hash(PASSWORD),
            Role.COORDINADOR, clock.instant()));
    }

    @Test
    void loginWithValidCredentialsOpensSessionAndAudits() {
        AuthSession s = service.login(" ANA@example.com ", PASSWORD, IP);

        assertThat(s.accessToken()).isEqualTo("jwt-" + ana.id());
        assertThat(s.refreshToken()).hasSizeGreaterThanOrEqualTo(43); // 256 bits en base64url
        assertThat(s.refreshTokenExpiresAt()).isEqualTo(clock.instant().plus(Duration.ofDays(14)));
        assertThat(s.user().role()).isEqualTo(Role.COORDINADOR);
        assertThat(tokens.byHash).hasSize(1).doesNotContainKey(s.refreshToken()); // solo se guarda el hash
        assertThat(audit.actions()).containsExactly("LOGIN_OK");
    }

    @Test
    void unknownEmailAndWrongPasswordGiveTheSameErrorAndSpendHashingTime() {
        assertThatThrownBy(() -> service.login("nadie@example.com", PASSWORD, IP))
            .isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> service.login("ana@example.com", "otra contraseña", IP))
            .isInstanceOf(InvalidCredentialsException.class);
        assertThatThrownBy(() -> service.login("no-es-un-correo", PASSWORD, IP))
            .isInstanceOf(InvalidCredentialsException.class);
        assertThat(hasher.simulated).isEqualTo(2); // correo desconocido y correo mal formado
        assertThat(audit.actions()).containsExactly("LOGIN_FALLIDO", "LOGIN_FALLIDO");
    }

    @Test
    void accountLocksAfterRepeatedFailuresEvenWithCorrectPassword() {
        for (int i = 0; i < LoginPolicy.MAX_FAILED_ATTEMPTS; i++) {
            assertThatThrownBy(() -> service.login("ana@example.com", "mal", IP))
                .isInstanceOf(InvalidCredentialsException.class);
        }
        assertThatThrownBy(() -> service.login("ana@example.com", PASSWORD, IP))
            .isInstanceOf(InvalidCredentialsException.class);
        assertThat(audit.actions()).last().isEqualTo("LOGIN_RECHAZADO");

        clock.advance(LoginPolicy.LOCK_DURATION);
        assertThat(service.login("ana@example.com", PASSWORD, IP).user().email()).isEqualTo("ana@example.com");
    }

    @Test
    void disabledUserCannotLogIn() {
        ana.changeStatus(UserStatus.DESACTIVADO);
        assertThatThrownBy(() -> service.login("ana@example.com", PASSWORD, IP))
            .isInstanceOf(InvalidCredentialsException.class);
    }

    @Test
    void refreshRotatesTokenWithinSameFamily() {
        AuthSession first = service.login("ana@example.com", PASSWORD, IP);
        clock.advance(Duration.ofMinutes(20));

        AuthSession second = service.refresh(first.refreshToken(), IP);

        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
        assertThat(tokens.active()).isEqualTo(1);
        assertThat(tokens.byHash.get(RefreshTokenCodec.hash(first.refreshToken())).revokeReason())
            .isEqualTo(RevokeReason.ROTADO);
    }

    @Test
    void reusingARotatedTokenAfterGraceRevokesTheWholeFamily() {
        AuthSession first = service.login("ana@example.com", PASSWORD, IP);
        AuthSession second = service.refresh(first.refreshToken(), IP);
        clock.advance(AuthService.REUSE_GRACE.plusSeconds(1));

        assertThatThrownBy(() -> service.refresh(first.refreshToken(), IP))
            .isInstanceOf(InvalidSessionException.class);
        assertThat(tokens.active()).isZero();
        assertThat(audit.actions()).contains("SESION_REUTILIZADA");
        // El token legítimo más reciente también deja de servir: el atacante y la víctima deben reautenticarse
        assertThatThrownBy(() -> service.refresh(second.refreshToken(), IP))
            .isInstanceOf(InvalidSessionException.class);
    }

    @Test
    void concurrentRefreshWithinGraceIsRejectedWithoutKillingTheSession() {
        AuthSession first = service.login("ana@example.com", PASSWORD, IP);
        AuthSession second = service.refresh(first.refreshToken(), IP);
        clock.advance(Duration.ofSeconds(2));

        assertThatThrownBy(() -> service.refresh(first.refreshToken(), IP))
            .isInstanceOf(InvalidSessionException.class);
        assertThat(service.refresh(second.refreshToken(), IP).refreshToken()).isNotBlank();
        assertThat(audit.actions()).doesNotContain("SESION_REUTILIZADA");
    }

    @Test
    void expiredOrUnknownOrMissingRefreshTokenIsRejected() {
        AuthSession s = service.login("ana@example.com", PASSWORD, IP);
        assertThatThrownBy(() -> service.refresh("desconocido", IP)).isInstanceOf(InvalidSessionException.class);
        assertThatThrownBy(() -> service.refresh(null, IP)).isInstanceOf(InvalidSessionException.class);
        clock.advance(Duration.ofDays(14));
        assertThatThrownBy(() -> service.refresh(s.refreshToken(), IP)).isInstanceOf(InvalidSessionException.class);
    }

    @Test
    void refreshFailsOnceTheUserIsDisabled() {
        AuthSession s = service.login("ana@example.com", PASSWORD, IP);
        ana.changeStatus(UserStatus.DESACTIVADO);
        assertThatThrownBy(() -> service.refresh(s.refreshToken(), IP)).isInstanceOf(InvalidSessionException.class);
    }

    @Test
    void logoutRevokesTokenAndIsIdempotent() {
        AuthSession s = service.login("ana@example.com", PASSWORD, IP);
        service.logout(s.refreshToken(), IP);
        service.logout(s.refreshToken(), IP);
        service.logout(null, IP);

        assertThat(tokens.active()).isZero();
        assertThat(audit.actions()).containsOnlyOnce("LOGOUT");
        assertThatThrownBy(() -> service.refresh(s.refreshToken(), IP)).isInstanceOf(InvalidSessionException.class);
    }

    @Test
    void changingPasswordRequiresCurrentOneAndClosesAllSessions() {
        service.login("ana@example.com", PASSWORD, IP);
        service.login("ana@example.com", PASSWORD, IP); // segundo dispositivo
        Actor actor = new Actor(ana.id(), "ana@example.com", IP);

        assertThatThrownBy(() -> service.changePassword(actor, "incorrecta", "nueva contraseña 2026"))
            .isInstanceOf(WrongCurrentPasswordException.class);

        service.changePassword(actor, PASSWORD, "nueva contraseña 2026");
        assertThat(tokens.active()).isZero();
        assertThat(service.login("ana@example.com", "nueva contraseña 2026", IP)).isNotNull();
        assertThat(audit.actions()).contains("CONTRASENA_CAMBIADA");
    }
}
