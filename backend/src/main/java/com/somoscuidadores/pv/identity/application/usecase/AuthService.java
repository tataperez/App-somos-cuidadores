package com.somoscuidadores.pv.identity.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.identity.application.port.input.Actor;
import com.somoscuidadores.pv.identity.application.port.input.AuthSession;
import com.somoscuidadores.pv.identity.application.port.input.AuthenticateUseCase;
import com.somoscuidadores.pv.identity.application.port.input.ChangeOwnPasswordUseCase;
import com.somoscuidadores.pv.identity.application.port.input.GetCurrentUserUseCase;
import com.somoscuidadores.pv.identity.application.port.input.UserView;
import com.somoscuidadores.pv.identity.application.port.output.AccessTokenIssuer;
import com.somoscuidadores.pv.identity.application.port.output.PasswordHasher;
import com.somoscuidadores.pv.identity.application.port.output.RefreshTokenRepository;
import com.somoscuidadores.pv.identity.application.port.output.UserRepository;
import com.somoscuidadores.pv.identity.domain.exception.InvalidCredentialsException;
import com.somoscuidadores.pv.identity.domain.exception.InvalidSessionException;
import com.somoscuidadores.pv.identity.domain.exception.UserNotFoundException;
import com.somoscuidadores.pv.identity.domain.exception.WrongCurrentPasswordException;
import com.somoscuidadores.pv.identity.domain.model.EmailAddress;
import com.somoscuidadores.pv.identity.domain.model.PasswordPolicy;
import com.somoscuidadores.pv.identity.domain.model.RefreshToken;
import com.somoscuidadores.pv.identity.domain.model.RevokeReason;
import com.somoscuidadores.pv.identity.domain.model.User;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class AuthService implements AuthenticateUseCase, GetCurrentUserUseCase, ChangeOwnPasswordUseCase {

    /**
     * Dos pestañas pueden renovar a la vez con la misma cookie: la segunda llega con un token recién rotado.
     * Dentro de esta ventana se rechaza sin tratarlo como robo (no se revoca la familia).
     */
    static final Duration REUSE_GRACE = Duration.ofSeconds(30);

    private static final String ENTITY = "USUARIO";

    private final UserRepository users;
    private final RefreshTokenRepository tokens;
    private final PasswordHasher hasher;
    private final AccessTokenIssuer accessTokens;
    private final RecordAuditEventUseCase audit;
    private final Clock clock;
    private final Duration refreshTtl;

    public AuthService(UserRepository users, RefreshTokenRepository tokens, PasswordHasher hasher,
                       AccessTokenIssuer accessTokens, RecordAuditEventUseCase audit, Clock clock,
                       @Value("${app.auth.refresh-token-ttl:P14D}") Duration refreshTtl) {
        this.users = users;
        this.tokens = tokens;
        this.hasher = hasher;
        this.accessTokens = accessTokens;
        this.audit = audit;
        this.clock = clock;
        this.refreshTtl = refreshTtl;
    }

    @Override
    @Transactional(noRollbackFor = InvalidCredentialsException.class)
    public AuthSession login(String rawEmail, String password, String ip) {
        Instant now = clock.instant();
        String pwd = password == null ? "" : password;
        EmailAddress email;
        try {
            email = new EmailAddress(rawEmail);
        } catch (InvalidInputException e) {
            hasher.simulateCheck(pwd);
            throw new InvalidCredentialsException();
        }

        Optional<User> found = users.findByEmailForUpdate(email);
        if (found.isEmpty()) {
            hasher.simulateCheck(pwd);
            record(null, email.value(), "LOGIN_FALLIDO", null, Map.of("motivo", "usuario-desconocido"), ip);
            throw new InvalidCredentialsException();
        }
        User user = found.get();
        if (!user.canAttemptLogin(now)) {
            hasher.simulateCheck(pwd);
            String motivo = user.status() == UserStatus.DESACTIVADO ? "desactivado" : "bloqueado";
            record(user.id(), email.value(), "LOGIN_RECHAZADO", user.id(), Map.of("motivo", motivo), ip);
            throw new InvalidCredentialsException();
        }
        if (!hasher.matches(pwd, user.passwordHash())) {
            user.recordFailedLogin(now);
            users.save(user);
            record(user.id(), email.value(), "LOGIN_FALLIDO", user.id(),
                Map.of("motivo", "contrasena-incorrecta", "bloqueada", user.isLocked(now)), ip);
            throw new InvalidCredentialsException();
        }

        user.recordSuccessfulLogin(now);
        User saved = users.save(user);
        record(saved.id(), email.value(), "LOGIN_OK", saved.id(), null, ip);
        return openSession(saved, UUID.randomUUID(), now);
    }

    @Override
    @Transactional(noRollbackFor = InvalidSessionException.class)
    public AuthSession refresh(String rawRefreshToken, String ip) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new InvalidSessionException();
        }
        Instant now = clock.instant();
        RefreshToken token = tokens.findByHashForUpdate(RefreshTokenCodec.hash(rawRefreshToken))
            .orElseThrow(InvalidSessionException::new);

        if (token.isRevoked()) {
            boolean benignRace = token.revokeReason() == RevokeReason.ROTADO
                && token.revokedAt().plus(REUSE_GRACE).isAfter(now);
            if (token.revokeReason() == RevokeReason.ROTADO && !benignRace) {
                int revoked = tokens.revokeFamily(token.familyId(), RevokeReason.REUTILIZACION, now);
                record(token.userId(), null, "SESION_REUTILIZADA", token.userId(),
                    Map.of("familia", token.familyId().toString(), "tokensRevocados", revoked), ip);
            }
            throw new InvalidSessionException();
        }
        if (token.isExpired(now)) {
            throw new InvalidSessionException();
        }
        User user = users.findById(token.userId()).orElseThrow(InvalidSessionException::new);
        if (user.status() != UserStatus.ACTIVO) {
            token.revoke(RevokeReason.CAMBIO_CUENTA, now);
            tokens.save(token);
            throw new InvalidSessionException();
        }
        token.revoke(RevokeReason.ROTADO, now);
        tokens.save(token);
        return openSession(user, token.familyId(), now);
    }

    @Override
    @Transactional
    public void logout(String rawRefreshToken, String ip) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            return;
        }
        Instant now = clock.instant();
        tokens.findByHashForUpdate(RefreshTokenCodec.hash(rawRefreshToken))
            .filter(t -> !t.isRevoked())
            .ifPresent(t -> {
                t.revoke(RevokeReason.CIERRE_SESION, now);
                tokens.save(t);
                record(t.userId(), null, "LOGOUT", t.userId(), null, ip);
            });
    }

    @Override
    @Transactional(readOnly = true)
    public UserView currentUser(UUID userId) {
        return users.findById(userId)
            .map(u -> UserView.from(u, clock.instant()))
            .orElseThrow(UserNotFoundException::new);
    }

    @Override
    @Transactional
    public void changePassword(Actor actor, String currentPassword, String newPassword) {
        Instant now = clock.instant();
        User user = users.findByIdForUpdate(actor.userId()).orElseThrow(UserNotFoundException::new);
        if (!hasher.matches(currentPassword == null ? "" : currentPassword, user.passwordHash())) {
            throw new WrongCurrentPasswordException();
        }
        PasswordPolicy.validate(newPassword, user.email());
        user.changePassword(hasher.hash(newPassword), now);
        users.save(user);
        tokens.revokeAllForUser(user.id(), RevokeReason.CAMBIO_CUENTA, now);
        record(user.id(), user.email().value(), "CONTRASENA_CAMBIADA", user.id(), null, actor.ipAddress());
    }

    private AuthSession openSession(User user, UUID familyId, Instant now) {
        String raw = RefreshTokenCodec.newRawToken();
        Instant refreshExpiresAt = now.plus(refreshTtl);
        tokens.save(RefreshToken.issue(user.id(), RefreshTokenCodec.hash(raw), familyId, now, refreshExpiresAt));
        AccessTokenIssuer.AccessToken access = accessTokens.issue(user, now);
        return new AuthSession(access.value(), access.expiresAt(), raw, refreshExpiresAt, UserView.from(user, now));
    }

    private void record(UUID actorId, String actorLabel, String action, UUID userId, Map<String, Object> changes,
                        String ip) {
        audit.record(new AuditEvent(actorId, actorLabel, action, ENTITY,
            userId == null ? null : userId.toString(), changes, ip));
    }
}
