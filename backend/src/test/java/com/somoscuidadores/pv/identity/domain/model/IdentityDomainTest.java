package com.somoscuidadores.pv.identity.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class IdentityDomainTest {

    static final Instant T0 = Instant.parse("2026-11-26T09:00:00Z");

    static User user() {
        return User.create(new EmailAddress("Ana@Example.com"), "Ana López", "hash", Role.TRABAJADOR, T0);
    }

    @Nested
    class Roles {

        @Test
        void administratorHasEveryPermission() {
            assertThat(Role.ADMINISTRADOR.permissions()).containsExactlyInAnyOrder(Permission.values());
        }

        @Test
        void coordinatorManagesOperationsButNotUsersRatesPayrollOrAudit() {
            assertThat(Role.COORDINADOR.permissions()).contains(
                Permission.CLIENTES_GESTIONAR, Permission.TRABAJADORES_GESTIONAR,
                Permission.SERVICIOS_GESTIONAR, Permission.CALENDARIO_VER_TODO);
            assertThat(Role.COORDINADOR.permissions()).doesNotContain(
                Permission.USUARIOS_GESTIONAR, Permission.TARIFAS_GESTIONAR,
                Permission.LIQUIDACIONES_GESTIONAR, Permission.AUDITORIA_VER);
        }

        @Test
        void workerOnlySeesOwnSchedule() {
            assertThat(Role.TRABAJADOR.permissions()).containsExactly(Permission.AGENDA_PROPIA);
        }
    }

    @Nested
    class Email {

        @Test
        void isNormalized() {
            assertThat(new EmailAddress("  Ana.Lopez@Example.COM ").value()).isEqualTo("ana.lopez@example.com");
        }

        @Test
        void rejectsMalformed() {
            assertThatThrownBy(() -> new EmailAddress("ana@")).isInstanceOf(InvalidInputException.class);
            assertThatThrownBy(() -> new EmailAddress(null)).isInstanceOf(InvalidInputException.class);
        }
    }

    @Nested
    class Passwords {

        final EmailAddress email = new EmailAddress("maria@example.com");

        @Test
        void acceptsLongPassphrase() {
            PasswordPolicy.validate("cuidar es querer 2026", email);
        }

        @Test
        void rejectsTooShortTooLongBlankOrContainingEmail() {
            assertThatThrownBy(() -> PasswordPolicy.validate("corta123", email)).hasMessageContaining("entre 12");
            assertThatThrownBy(() -> PasswordPolicy.validate("x".repeat(65), email)).hasMessageContaining("entre 12");
            assertThatThrownBy(() -> PasswordPolicy.validate(" ".repeat(14), email)).hasMessageContaining("espacios");
            assertThatThrownBy(() -> PasswordPolicy.validate("soy-MARIA-2026!", email)).hasMessageContaining("correo");
        }

        @Test
        void rejectsMoreThan72BytesEvenIfUnder64Characters() {
            // 40 caracteres de 2 bytes = 80 bytes: BCrypt no puede procesarlos
            assertThatThrownBy(() -> PasswordPolicy.validate("ñ".repeat(40), email)).hasMessageContaining("larga");
        }
    }

    @Nested
    class Lockout {

        @Test
        void locksAfterMaxFailedAttemptsForLockDuration() {
            User u = user();
            for (int i = 1; i < LoginPolicy.MAX_FAILED_ATTEMPTS; i++) {
                u.recordFailedLogin(T0);
                assertThat(u.isLocked(T0)).isFalse();
            }
            u.recordFailedLogin(T0);
            assertThat(u.isLocked(T0)).isTrue();
            assertThat(u.canAttemptLogin(T0.plus(Duration.ofMinutes(14)))).isFalse();
            assertThat(u.canAttemptLogin(T0.plus(LoginPolicy.LOCK_DURATION))).isTrue();
        }

        @Test
        void attemptsDuringLockDoNotExtendIt() {
            User u = user();
            for (int i = 0; i < LoginPolicy.MAX_FAILED_ATTEMPTS; i++) {
                u.recordFailedLogin(T0);
            }
            Instant lockedUntil = u.lockedUntil();
            u.recordFailedLogin(T0.plusSeconds(60));
            assertThat(u.lockedUntil()).isEqualTo(lockedUntil);
        }

        @Test
        void successfulLoginResetsCounter() {
            User u = user();
            u.recordFailedLogin(T0);
            u.recordFailedLogin(T0);
            u.recordSuccessfulLogin(T0);
            assertThat(u.failedLoginAttempts()).isZero();
            assertThat(u.lastLoginAt()).isEqualTo(T0);
        }

        @Test
        void disabledUserCannotAttemptLogin() {
            User u = user();
            u.changeStatus(UserStatus.DESACTIVADO);
            assertThat(u.canAttemptLogin(T0)).isFalse();
        }
    }

    @Nested
    class RefreshTokens {

        @Test
        void revokeKeepsFirstReasonAndExpiryIsExclusive() {
            RefreshToken t = RefreshToken.issue(user().id(), "h", user().id(), T0, T0.plusSeconds(60));
            assertThat(t.isExpired(T0.plusSeconds(59))).isFalse();
            assertThat(t.isExpired(T0.plusSeconds(60))).isTrue();
            t.revoke(RevokeReason.ROTADO, T0);
            t.revoke(RevokeReason.CIERRE_SESION, T0.plusSeconds(5));
            assertThat(t.revokeReason()).isEqualTo(RevokeReason.ROTADO);
            assertThat(t.revokedAt()).isEqualTo(T0);
        }
    }
}
