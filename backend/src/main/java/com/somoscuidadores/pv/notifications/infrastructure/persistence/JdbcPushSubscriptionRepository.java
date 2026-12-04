package com.somoscuidadores.pv.notifications.infrastructure.persistence;

import com.somoscuidadores.pv.notifications.application.port.output.PushSubscriptionRepository;
import com.somoscuidadores.pv.notifications.domain.model.PushSubscription;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcPushSubscriptionRepository implements PushSubscriptionRepository {

    private final JdbcClient jdbc;

    JdbcPushSubscriptionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<PushSubscription> of(UUID userId) {
        return jdbc.sql("""
                select id, user_id, endpoint, p256dh, auth, user_agent, created_at
                from push_subscription where user_id = :u order by created_at
                """)
            .param("u", userId)
            .query((rs, n) -> new PushSubscription(rs.getObject("id", UUID.class), rs.getObject("user_id", UUID.class),
                rs.getString("endpoint"), rs.getString("p256dh"), rs.getString("auth"), rs.getString("user_agent"),
                rs.getObject("created_at", OffsetDateTime.class).toInstant()))
            .list();
    }

    @Override
    public boolean any(UUID userId) {
        return jdbc.sql("select exists (select 1 from push_subscription where user_id = :u)")
            .param("u", userId).query(Boolean.class).single();
    }

    @Override
    public void save(PushSubscription s) {
        jdbc.sql("""
                insert into push_subscription (id, user_id, endpoint, p256dh, auth, user_agent, created_at)
                values (:id, :u, :endpoint, :p256dh, :auth, :ua, :at)
                on conflict (endpoint) do update
                set user_id = excluded.user_id, p256dh = excluded.p256dh, auth = excluded.auth,
                    user_agent = excluded.user_agent
                """)
            .param("id", s.id()).param("u", s.userId()).param("endpoint", s.endpoint()).param("p256dh", s.p256dh())
            .param("auth", s.auth()).param("ua", s.userAgent()).param("at", s.createdAt().atOffset(ZoneOffset.UTC))
            .update();
    }

    @Override
    public boolean delete(UUID userId, String endpoint) {
        return jdbc.sql("delete from push_subscription where user_id = :u and endpoint = :e")
            .param("u", userId).param("e", endpoint).update() == 1;
    }

    @Override
    public void deleteById(UUID id) {
        jdbc.sql("delete from push_subscription where id = :id").param("id", id).update();
    }
}
