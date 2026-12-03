package com.somoscuidadores.pv.notifications.application.port.input;

import com.somoscuidadores.pv.notifications.domain.model.Notification;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import java.util.List;
import java.util.UUID;

/** Los avisos de la persona que ha iniciado sesión (solo los suyos). */
public interface MyNotificationsUseCase {

    List<Notification> mine(Actor actor, int limit);

    long unreadCount(Actor actor);

    void markRead(UUID notificationId, Actor actor);

    void markAllRead(Actor actor);
}
