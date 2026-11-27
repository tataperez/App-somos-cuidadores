package com.somoscuidadores.pv.identity.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.identity.application.port.output.AccessTokenIssuer;
import com.somoscuidadores.pv.identity.application.port.output.PasswordHasher;
import com.somoscuidadores.pv.identity.application.port.output.RefreshTokenRepository;
import com.somoscuidadores.pv.identity.application.port.output.UserRepository;
import com.somoscuidadores.pv.identity.domain.model.EmailAddress;
import com.somoscuidadores.pv.identity.domain.model.RefreshToken;
import com.somoscuidadores.pv.identity.domain.model.RevokeReason;
import com.somoscuidadores.pv.identity.domain.model.User;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Dobles en memoria de los puertos de salida: prueban los casos de uso sin Spring ni base de datos. */
final class Fakes {

    private Fakes() {
    }

    static final class Users implements UserRepository {
        final Map<UUID, User> byId = new LinkedHashMap<>();

        @Override public Optional<User> findById(UUID id) { return Optional.ofNullable(byId.get(id)); }
        @Override public Optional<User> findByIdForUpdate(UUID id) { return findById(id); }
        @Override public Optional<User> findByEmailForUpdate(EmailAddress email) {
            return byId.values().stream().filter(u -> u.email().equals(email)).findFirst();
        }
        @Override public boolean existsByEmail(EmailAddress email) { return findByEmailForUpdate(email).isPresent(); }
        @Override public boolean existsAny() { return !byId.isEmpty(); }
        @Override public List<User> findAllOrderByName() {
            return byId.values().stream().sorted(Comparator.comparing(User::fullName)).toList();
        }
        @Override public long lockAndCountActiveAdministrators() {
            return byId.values().stream().filter(User::isActiveAdministrator).count();
        }
        @Override public User save(User user) { byId.put(user.id(), user); return user; }
    }

    static final class Tokens implements RefreshTokenRepository {
        final Map<String, RefreshToken> byHash = new LinkedHashMap<>();

        @Override public Optional<RefreshToken> findByHashForUpdate(String h) { return Optional.ofNullable(byHash.get(h)); }
        @Override public void save(RefreshToken t) { byHash.put(t.tokenHash(), t); }
        @Override public int revokeFamily(UUID familyId, RevokeReason reason, Instant now) {
            return revokeWhere(t -> t.familyId().equals(familyId), reason, now);
        }
        @Override public int revokeAllForUser(UUID userId, RevokeReason reason, Instant now) {
            return revokeWhere(t -> t.userId().equals(userId), reason, now);
        }
        private int revokeWhere(java.util.function.Predicate<RefreshToken> p, RevokeReason reason, Instant now) {
            int n = 0;
            for (RefreshToken t : byHash.values()) {
                if (p.test(t) && !t.isRevoked()) {
                    t.revoke(reason, now);
                    n++;
                }
            }
            return n;
        }
        long active() { return byHash.values().stream().filter(t -> !t.isRevoked()).count(); }
    }

    static final class Hasher implements PasswordHasher {
        int simulated;
        @Override public String hash(String raw) { return "h:" + raw; }
        @Override public boolean matches(String raw, String hash) { return ("h:" + raw).equals(hash); }
        @Override public void simulateCheck(String raw) { simulated++; }
    }

    static final class Issuer implements AccessTokenIssuer {
        @Override public AccessToken issue(User user, Instant now) {
            return new AccessToken("jwt-" + user.id(), now.plus(Duration.ofMinutes(15)));
        }
    }

    static final class Audit implements RecordAuditEventUseCase {
        final List<AuditEvent> events = new ArrayList<>();
        @Override public void record(AuditEvent event) { events.add(event); }
        List<String> actions() { return events.stream().map(AuditEvent::action).toList(); }
    }

    static final class MutableClock extends Clock {
        Instant now;
        MutableClock(Instant now) { this.now = now; }
        void advance(Duration d) { now = now.plus(d); }
        @Override public ZoneId getZone() { return ZoneId.of("Europe/Madrid"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }
}
