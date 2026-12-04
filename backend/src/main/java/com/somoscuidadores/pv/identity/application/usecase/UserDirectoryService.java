package com.somoscuidadores.pv.identity.application.usecase;

import com.somoscuidadores.pv.identity.application.port.input.UserDirectoryUseCase;
import com.somoscuidadores.pv.identity.application.port.output.UserRepository;
import com.somoscuidadores.pv.identity.domain.model.Permission;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserDirectoryService implements UserDirectoryUseCase {

    private final UserRepository users;

    public UserDirectoryService(UserRepository users) {
        this.users = users;
    }

    @Override
    @Transactional(readOnly = true)
    public List<UUID> activeUsersWith(Permission permission) {
        return users.findAllOrderByName().stream()
            .filter(u -> u.status() == UserStatus.ACTIVO && u.role().grants(permission))
            .map(u -> u.id())
            .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserContact> contact(UUID userId) {
        return users.findById(userId)
            .map(u -> new UserContact(u.id(), u.email().value(), u.fullName(), u.status() == UserStatus.ACTIVO));
    }
}
