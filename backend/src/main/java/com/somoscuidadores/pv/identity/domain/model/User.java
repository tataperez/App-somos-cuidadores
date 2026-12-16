package com.somoscuidadores.pv.identity.domain.model;

import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** Usuario de la aplicación (agregado). La contraseña solo existe como hash. */
public class User {

    private final UUID id;
    private EmailAddress email;
    private String fullName;
    private String passwordHash;
    private Role role;
    private UserStatus status;
    private int failedLoginAttempts;
    private Instant lockedUntil;
    private Instant lastLoginAt;
    private Instant passwordChangedAt;
    /** La contraseña la puso la oficina (o se envió por correo): hay que cambiarla al entrar. */
    private boolean mustChangePassword;
    private final Instant createdAt;
    private final Long version;

    @SuppressWarnings("java:S107") // reconstrucción desde persistencia
    public User(UUID id, EmailAddress email, String fullName, String passwordHash, Role role, UserStatus status,
                int failedLoginAttempts, Instant lockedUntil, Instant lastLoginAt, Instant passwordChangedAt,
                Instant createdAt, Long version) {
        this(id, email, fullName, passwordHash, role, status, failedLoginAttempts, lockedUntil, lastLoginAt,
            passwordChangedAt, false, createdAt, version);
    }

    @SuppressWarnings("java:S107") // reconstrucción desde persistencia
    public User(UUID id, EmailAddress email, String fullName, String passwordHash, Role role, UserStatus status,
                int failedLoginAttempts, Instant lockedUntil, Instant lastLoginAt, Instant passwordChangedAt,
                boolean mustChangePassword, Instant createdAt, Long version) {
        this.id = Objects.requireNonNull(id);
        this.email = Objects.requireNonNull(email);
        this.fullName = requireName(fullName);
        this.passwordHash = Objects.requireNonNull(passwordHash);
        this.role = Objects.requireNonNull(role);
        this.status = Objects.requireNonNull(status);
        this.failedLoginAttempts = failedLoginAttempts;
        this.lockedUntil = lockedUntil;
        this.lastLoginAt = lastLoginAt;
        this.passwordChangedAt = passwordChangedAt;
        this.mustChangePassword = mustChangePassword;
        this.createdAt = createdAt;
        this.version = version;
    }

    public static User create(EmailAddress email, String fullName, String passwordHash, Role role, Instant now) {
        return new User(UUID.randomUUID(), email, fullName, passwordHash, role, UserStatus.ACTIVO,
            0, null, null, now, false, now, null);
    }

    /** Alta hecha por la oficina con una contraseña inicial: la persona tendrá que cambiarla al entrar. */
    public static User createWithInitialPassword(EmailAddress email, String fullName, String passwordHash, Role role,
                                                 Instant now) {
        return new User(UUID.randomUUID(), email, fullName, passwordHash, role, UserStatus.ACTIVO,
            0, null, null, now, true, now, null);
    }

    private static String requireName(String name) {
        String n = name == null ? "" : name.strip();
        if (n.isEmpty() || n.length() > 200) {
            throw new InvalidInputException("nombre-invalido", "El nombre es obligatorio (máximo 200 caracteres).");
        }
        return n;
    }

    public boolean isLocked(Instant now) {
        return lockedUntil != null && now.isBefore(lockedUntil);
    }

    /** Puede intentar iniciar sesión: activo y no bloqueado temporalmente. */
    public boolean canAttemptLogin(Instant now) {
        return status == UserStatus.ACTIVO && !isLocked(now);
    }

    /** Suma un intento fallido; al llegar al máximo bloquea la cuenta durante {@link LoginPolicy#LOCK_DURATION}. */
    public void recordFailedLogin(Instant now) {
        if (isLocked(now)) {
            return; // ya bloqueada: los intentos durante el bloqueo no lo prolongan
        }
        failedLoginAttempts++;
        if (failedLoginAttempts >= LoginPolicy.MAX_FAILED_ATTEMPTS) {
            lockedUntil = now.plus(LoginPolicy.LOCK_DURATION);
            failedLoginAttempts = 0;
        }
    }

    public void recordSuccessfulLogin(Instant now) {
        failedLoginAttempts = 0;
        lockedUntil = null;
        lastLoginAt = now;
    }

    /** La persona cambia su propia contraseña: deja de tener una contraseña provisional. */
    public void changePassword(String newHash, Instant now) {
        this.passwordHash = Objects.requireNonNull(newHash);
        this.passwordChangedAt = now;
        this.failedLoginAttempts = 0;
        this.lockedUntil = null;
        this.mustChangePassword = false;
    }

    /** La oficina pone una contraseña provisional (restablecer o reenviar bienvenida): hay que cambiarla al entrar. */
    public void setProvisionalPassword(String newHash, Instant now) {
        changePassword(newHash, now);
        this.mustChangePassword = true;
    }

    /** Cambia el correo, que es también el usuario para entrar. La unicidad la comprueba el caso de uso. */
    public void changeEmail(EmailAddress newEmail) {
        this.email = Objects.requireNonNull(newEmail);
    }

    public void rename(String newName) {
        this.fullName = requireName(newName);
    }

    public void changeRole(Role newRole) {
        this.role = Objects.requireNonNull(newRole);
    }

    public void changeStatus(UserStatus newStatus) {
        this.status = Objects.requireNonNull(newStatus);
    }

    public boolean isActiveAdministrator() {
        return role == Role.ADMINISTRADOR && status == UserStatus.ACTIVO;
    }

    public UUID id() { return id; }
    public EmailAddress email() { return email; }
    public String fullName() { return fullName; }
    public String passwordHash() { return passwordHash; }
    public Role role() { return role; }
    public UserStatus status() { return status; }
    public int failedLoginAttempts() { return failedLoginAttempts; }
    public Instant lockedUntil() { return lockedUntil; }
    public Instant lastLoginAt() { return lastLoginAt; }
    public Instant passwordChangedAt() { return passwordChangedAt; }
    public boolean mustChangePassword() { return mustChangePassword; }
    public Instant createdAt() { return createdAt; }
    public Long version() { return version; }
}
