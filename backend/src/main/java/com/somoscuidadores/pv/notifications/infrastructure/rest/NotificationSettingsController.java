package com.somoscuidadores.pv.notifications.infrastructure.rest;

import com.somoscuidadores.pv.notifications.application.port.input.NotificationSettingsUseCase;
import com.somoscuidadores.pv.notifications.application.port.input.NotificationSettingsUseCase.Settings;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Preferencias de avisos y dispositivos con push de la persona que ha iniciado sesión (cualquier rol). */
@RestController
@RequestMapping("/api/v1/notifications")
@Tag(name = "Avisos")
class NotificationSettingsController {

    private final NotificationSettingsUseCase settings;

    NotificationSettingsController(NotificationSettingsUseCase settings) {
        this.settings = settings;
    }

    record PreferencesRequest(@NotNull Boolean emailEnabled, @NotNull Boolean pushEnabled,
                              @Size(max = 254, message = "El correo es demasiado largo") String email) {
    }

    record PublicKeyResponse(String publicKey) {
    }

    record SubscriptionKeys(@NotBlank @Size(max = 200) String p256dh, @NotBlank @Size(max = 100) String auth) {
    }

    record SubscriptionRequest(@NotBlank @Size(max = 1000) String endpoint, @NotNull @Valid SubscriptionKeys keys) {
    }

    record UnsubscribeRequest(@NotBlank @Size(max = 1000) String endpoint) {
    }

    @GetMapping("/me/preferences")
    @Operation(summary = "Cómo recibo los avisos (correo, push, dispositivos)")
    Settings preferences(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return settings.settings(RequestActor.of(jwt, request));
    }

    @PutMapping("/me/preferences")
    Settings update(@Valid @RequestBody PreferencesRequest body, @AuthenticationPrincipal Jwt jwt,
                    HttpServletRequest request) {
        return settings.update(RequestActor.of(jwt, request), body.emailEnabled(), body.pushEnabled(), body.email());
    }

    @GetMapping("/push/public-key")
    @Operation(summary = "Clave pública VAPID para activar el push (null si no está configurado)")
    PublicKeyResponse publicKey() {
        return new PublicKeyResponse(settings.pushPublicKey());
    }

    @PostMapping("/me/push-subscriptions")
    @Operation(summary = "Activar los avisos push en este navegador")
    ResponseEntity<Void> subscribe(@Valid @RequestBody SubscriptionRequest body, @AuthenticationPrincipal Jwt jwt,
                                   HttpServletRequest request) {
        settings.subscribe(RequestActor.of(jwt, request), body.endpoint(), body.keys().p256dh(), body.keys().auth(),
            request.getHeader(HttpHeaders.USER_AGENT));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/me/push-subscriptions")
    @Operation(summary = "Desactivar los avisos push en este navegador")
    ResponseEntity<Void> unsubscribe(@Valid @RequestBody UnsubscribeRequest body, @AuthenticationPrincipal Jwt jwt,
                                     HttpServletRequest request) {
        settings.unsubscribe(RequestActor.of(jwt, request), body.endpoint());
        return ResponseEntity.noContent().build();
    }
}
