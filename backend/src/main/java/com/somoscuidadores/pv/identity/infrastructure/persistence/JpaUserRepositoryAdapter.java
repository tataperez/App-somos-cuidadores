package com.somoscuidadores.pv.identity.infrastructure.persistence;

import com.somoscuidadores.pv.identity.application.port.output.UserRepository;
import com.somoscuidadores.pv.identity.domain.model.EmailAddress;
import com.somoscuidadores.pv.identity.domain.model.Role;
import com.somoscuidadores.pv.identity.domain.model.User;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Repository;

@Repository
class JpaUserRepositoryAdapter implements UserRepository {

    private final UserJpaRepository jpa;

    JpaUserRepositoryAdapter(UserJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<User> findById(UUID id) {
        return jpa.findById(id).map(JpaUserRepositoryAdapter::toDomain);
    }

    @Override
    public Optional<User> findByIdForUpdate(UUID id) {
        return jpa.lockById(id).map(JpaUserRepositoryAdapter::toDomain);
    }

    @Override
    public Optional<User> findByEmailForUpdate(EmailAddress email) {
        return jpa.lockByEmail(email.value()).map(JpaUserRepositoryAdapter::toDomain);
    }

    @Override
    public boolean existsByEmail(EmailAddress email) {
        return jpa.existsByEmail(email.value());
    }

    @Override
    public boolean existsAny() {
        return jpa.count() > 0;
    }

    @Override
    public List<User> findAllOrderByName() {
        return jpa.findAllByOrderByFullNameAscEmailAsc().stream().map(JpaUserRepositoryAdapter::toDomain).toList();
    }

    @Override
    public long lockAndCountActiveAdministrators() {
        return jpa.lockByRoleAndStatus(Role.ADMINISTRADOR, UserStatus.ACTIVO).size();
    }

    @Override
    public User save(User user) {
        UserJpaEntity e = jpa.findById(user.id()).orElseGet(UserJpaEntity::new);
        if (e.id != null && !Objects.equals(e.version, user.version())) {
            throw new ObjectOptimisticLockingFailureException(UserJpaEntity.class, user.id());
        }
        if (e.id == null) {
            e.id = user.id();
            e.email = user.email().value();
            e.createdAt = user.createdAt();
            e.updatedAt = user.createdAt();
        }
        e.fullName = user.fullName();
        e.passwordHash = user.passwordHash();
        e.role = user.role();
        e.status = user.status();
        e.failedLoginAttempts = user.failedLoginAttempts();
        e.lockedUntil = user.lockedUntil();
        e.lastLoginAt = user.lastLoginAt();
        e.passwordChangedAt = user.passwordChangedAt();
        e.mustChangePassword = user.mustChangePassword();
        return toDomain(jpa.saveAndFlush(e));
    }

    static User toDomain(UserJpaEntity e) {
        return new User(e.id, new EmailAddress(e.email), e.fullName, e.passwordHash, e.role, e.status,
            e.failedLoginAttempts, e.lockedUntil, e.lastLoginAt, e.passwordChangedAt, e.mustChangePassword, e.createdAt,
            e.version);
    }
}
