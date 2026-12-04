package com.somoscuidadores.pv.notifications.infrastructure.persistence;

import com.somoscuidadores.pv.notifications.application.port.output.PreferenceRepository;
import com.somoscuidadores.pv.notifications.domain.model.NotificationPreferences;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPreferenceRepository implements PreferenceRepository {

    private final JdbcClient jdbc;

    JdbcPreferenceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<NotificationPreferences> find(UUID userId) {
        return jdbc.sql("select user_id, email_enabled, push_enabled, email from notification_preference where user_id = :u")
            .param("u", userId)
            .query((rs, n) -> new NotificationPreferences(rs.getObject("user_id", UUID.class),
                rs.getBoolean("email_enabled"), rs.getBoolean("push_enabled"), rs.getString("email")))
            .optional();
    }

    @Override
    public void save(NotificationPreferences p, Instant now) {
        jdbc.sql("""
                insert into notification_preference (user_id, email_enabled, push_enabled, email, updated_at)
                values (:u, :e, :p, :mail, :now)
                on conflict (user_id) do update
                set email_enabled = excluded.email_enabled, push_enabled = excluded.push_enabled,
                    email = excluded.email, updated_at = excluded.updated_at
                """)
            .param("u", p.userId()).param("e", p.emailEnabled()).param("p", p.pushEnabled())
            .param("mail", p.email()).param("now", now.atOffset(ZoneOffset.UTC))
            .update();
    }
}
