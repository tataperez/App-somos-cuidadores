package com.somoscuidadores.pv.identity.infrastructure.rest;

import com.somoscuidadores.pv.identity.application.port.input.AuthSession;
import com.somoscuidadores.pv.identity.application.port.input.AuthenticateUseCase;
import com.somoscuidadores.pv.identity.application.port.input.ChangeOwnPasswordUseCase;
import com.somoscuidadores.pv.identity.application.port.input.GetCurrentUserUseCase;
import com.somoscuidadores.pv.identity.application.port.input.UserView;
import com.somoscuidadores.pv.identity.domain.exception.InvalidSessionException;
import com.somoscuidadores.pv.identity.infrastructure.rest.AuthDtos.ChangePasswordRequest;
import com.somoscuidadores.pv.identity.infrastructure.rest.AuthDtos.LoginRequest;
import com.somoscuidadores.pv.identity.infrastructure.rest.AuthDtos.TokenResponse;
import com.somoscuidadores.pv.shared.infrastructure.rest.GlobalExceptionHandler;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.time.Clock;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Autenticación", description = "Inicio y cierre de sesión, renovación y cambio de contraseña")
class AuthController {

    private final AuthenticateUseCase auth;
    private final GetCurrentUserUseCase currentUser;
    private final ChangeOwnPasswordUseCase changePassword;
    private final RefreshCookie cookie;
    private final Clock clock;

    AuthController(AuthenticateUseCase auth, GetCurrentUserUseCase currentUser,
                   ChangeOwnPasswordUseCase changePassword, RefreshCookie cookie, Clock clock) {
        this.auth = auth;
        this.currentUser = currentUser;
        this.changePassword = changePassword;
        this.cookie = cookie;
        this.clock = clock;
    }

    @PostMapping("/login")
    @Operation(summary = "Inicia sesión. Devuelve el access token y deja el refresh token en una cookie HttpOnly")
    ResponseEntity<TokenResponse> login(@Valid @RequestBody LoginRequest body, HttpServletRequest request) {
        return withSession(auth.login(body.email(), body.password(), request.getRemoteAddr()));
    }

    @PostMapping("/refresh")
    @Operation(summary = "Renueva el access token usando la cookie (rota el refresh token)")
    ResponseEntity<?> refresh(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken,
            HttpServletRequest request) {
        try {
            return withSession(auth.refresh(refreshToken, request.getRemoteAddr()));
        } catch (InvalidSessionException e) {
            // Borra la cookie inválida para que el navegador no la siga enviando
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .header(HttpHeaders.SET_COOKIE, cookie.clear())
                .body(GlobalExceptionHandler.problem(HttpStatus.UNAUTHORIZED, e.code(), e.getMessage()));
        }
    }

    @PostMapping("/logout")
    @Operation(summary = "Cierra la sesión: revoca el refresh token y borra la cookie")
    ResponseEntity<Void> logout(
            @CookieValue(name = RefreshCookie.NAME, required = false) String refreshToken,
            HttpServletRequest request) {
        auth.logout(refreshToken, request.getRemoteAddr());
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.clear()).build();
    }

    @GetMapping("/me")
    @Operation(summary = "Usuario autenticado, con su rol y permisos")
    UserView me(@AuthenticationPrincipal Jwt jwt) {
        return currentUser.currentUser(UUID.fromString(jwt.getSubject()));
    }

    @PostMapping("/password")
    @Operation(summary = "Cambia la propia contraseña y cierra todas las sesiones")
    ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest body,
                                        @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        changePassword.changePassword(RequestActor.of(jwt, request), body.currentPassword(), body.newPassword());
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookie.clear()).build();
    }

    private ResponseEntity<TokenResponse> withSession(AuthSession session) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.noStore())
            .header(HttpHeaders.SET_COOKIE,
                cookie.issue(session.refreshToken(), session.refreshTokenExpiresAt(), clock.instant()))
            .body(TokenResponse.from(session));
    }
}
