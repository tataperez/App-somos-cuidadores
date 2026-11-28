package com.somoscuidadores.pv.identity.infrastructure.rest;

import com.somoscuidadores.pv.identity.application.port.input.CreateUserCommand;
import com.somoscuidadores.pv.identity.application.port.input.ManageUsersUseCase;
import com.somoscuidadores.pv.identity.application.port.input.UpdateUserCommand;
import com.somoscuidadores.pv.identity.application.port.input.UserView;
import com.somoscuidadores.pv.identity.domain.model.Role;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@PreAuthorize("hasAuthority('USUARIOS_GESTIONAR')")
@Tag(name = "Usuarios", description = "Gestión de usuarios y roles (solo administración)")
class UserController {

    private final ManageUsersUseCase users;

    UserController(ManageUsersUseCase users) {
        this.users = users;
    }

    record CreateUserRequest(
            @NotBlank(message = "El correo es obligatorio") @Size(max = 254) String email,
            @NotBlank(message = "El nombre es obligatorio") @Size(max = 200) String fullName,
            @NotNull(message = "El rol es obligatorio") Role role,
            @NotBlank(message = "La contraseña inicial es obligatoria") @Size(max = 256) String password) {

        @Override
        public String toString() {
            return "CreateUserRequest[email=" + email + ", role=" + role + ", password=***]";
        }
    }

    record UpdateUserRequest(
            @Size(min = 1, max = 200) String fullName,
            Role role,
            UserStatus status,
            @Size(max = 256) String newPassword) {

        @Override
        public String toString() {
            return "UpdateUserRequest[fullName=" + fullName + ", role=" + role + ", status=" + status + "]";
        }
    }

    @GetMapping
    @Operation(summary = "Lista los usuarios ordenados por nombre")
    List<UserView> list() {
        return users.list();
    }

    @PostMapping
    @Operation(summary = "Crea un usuario con una contraseña inicial")
    ResponseEntity<UserView> create(@Valid @RequestBody CreateUserRequest body,
                                    @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        UserView created = users.create(
            new CreateUserCommand(body.email(), body.fullName(), body.role(), body.password()),
            RequestActor.of(jwt, request));
        return ResponseEntity.created(URI.create("/api/v1/users/" + created.id())).body(created);
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Cambia nombre, rol o estado, o restablece la contraseña (cierra sus sesiones)")
    UserView update(@PathVariable UUID id, @Valid @RequestBody UpdateUserRequest body,
                    @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return users.update(id,
            new UpdateUserCommand(body.fullName(), body.role(), body.status(), body.newPassword()),
            RequestActor.of(jwt, request));
    }
}
