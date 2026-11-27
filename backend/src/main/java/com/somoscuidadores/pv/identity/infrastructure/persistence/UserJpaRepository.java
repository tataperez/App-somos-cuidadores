package com.somoscuidadores.pv.identity.infrastructure.persistence;

import com.somoscuidadores.pv.identity.domain.model.Role;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface UserJpaRepository extends JpaRepository<UserJpaEntity, UUID> {

    boolean existsByEmail(String email);

    List<UserJpaEntity> findAllByOrderByFullNameAscEmailAsc();

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserJpaEntity u where u.email = :email")
    Optional<UserJpaEntity> lockByEmail(@Param("email") String email);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserJpaEntity u where u.id = :id")
    Optional<UserJpaEntity> lockById(@Param("id") UUID id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from UserJpaEntity u where u.role = :role and u.status = :status")
    List<UserJpaEntity> lockByRoleAndStatus(@Param("role") Role role, @Param("status") UserStatus status);
}
