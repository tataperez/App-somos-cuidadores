package com.somoscuidadores.pv.notifications.infrastructure.rest;

import com.somoscuidadores.pv.notifications.application.port.input.MyNotificationsUseCase;
import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Avisos de la persona que ha iniciado sesión (cualquier rol; solo los suyos). */
@RestController
@RequestMapping("/api/v1/notifications/me")
@Tag(name = "Avisos")
class MyNotificationsController {

    private final MyNotificationsUseCase notifications;

    MyNotificationsController(MyNotificationsUseCase notifications) {
        this.notifications = notifications;
    }

    record NotificationResponse(UUID id, NotificationKind kind, String title, String body, String link,
                                UUID serviceId, Instant createdAt, Instant readAt) {
    }

    record CountResponse(long unread) {
    }

    @GetMapping
    @Operation(summary = "Mis últimos avisos (por defecto 30, máximo 100)")
    List<NotificationResponse> mine(@RequestParam(defaultValue = "30") int limit, @AuthenticationPrincipal Jwt jwt,
                                    HttpServletRequest request) {
        return notifications.mine(RequestActor.of(jwt, request), limit).stream()
            .map(n -> new NotificationResponse(n.id(), n.kind(), n.title(), n.body(), n.link(), n.serviceId(),
                n.createdAt(), n.readAt()))
            .toList();
    }

    @GetMapping("/unread-count")
    CountResponse unread(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return new CountResponse(notifications.unreadCount(RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/read")
    ResponseEntity<Void> read(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        notifications.markRead(id, RequestActor.of(jwt, request));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read-all")
    ResponseEntity<Void> readAll(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        notifications.markAllRead(RequestActor.of(jwt, request));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Elimino uno de mis avisos")
    ResponseEntity<Void> delete(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        notifications.delete(id, RequestActor.of(jwt, request));
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/read")
    @Operation(summary = "Elimino todos mis avisos ya leídos")
    ResponseEntity<Void> deleteRead(@AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        notifications.deleteRead(RequestActor.of(jwt, request));
        return ResponseEntity.noContent().build();
    }
}
