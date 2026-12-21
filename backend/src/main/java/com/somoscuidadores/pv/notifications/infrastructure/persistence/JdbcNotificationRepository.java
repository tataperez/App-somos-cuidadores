package com.somoscuidadores.pv.notifications.infrastructure.persistence;

import com.somoscuidadores.pv.notifications.application.port.output.NotificationRepository;
import com.somoscuidadores.pv.notifications.domain.model.Notification;
import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcNotificationRepository implements NotificationRepository {

    private final JdbcClient jdbc;

    JdbcNotificationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean insertIfAbsent(Notification n) {
        return jdbc.sql("""
                insert into notification (id, recipient_user_id, kind, title, body, link, service_id, dedupe_key,
                                          created_at)
                values (:id, :to, :kind, :title, :body, :link, :service, :key, :at)
                on conflict (recipient_user_id, dedupe_key) do nothing
                """)
            .param("id", n.id()).param("to", n.recipientUserId()).param("kind", n.kind().name())
            .param("title", n.title()).param("body", n.body()).param("link", n.link())
            .param("service", n.serviceId()).param("key", n.dedupeKey()).param("at", odt(n.createdAt()))
            .update() == 1;
    }

    @Override
    public int purge(Instant readBefore, Instant createdBefore) {
        return jdbc.sql("""
                delete from notification n
                where (n.created_at < :created or (n.read_at is not null and n.read_at < :read))
                  and not exists (select 1 from notification_delivery d
                                  where d.notification_id = n.id and d.status = 'PENDIENTE')
                """)
            .param("created", odt(createdBefore)).param("read", odt(readBefore))
            .update();
    }

    @Override
    public List<Notification> latest(UUID recipientUserId, int limit) {
        return jdbc.sql("""
                select id, recipient_user_id, kind, title, body, link, service_id, dedupe_key, created_at, read_at
                from notification where recipient_user_id = :to and deleted_at is null
                order by created_at desc, id limit :limit
                """)
            .param("to", recipientUserId).param("limit", limit)
            .query(JdbcNotificationRepository::notification).list();
    }

    @Override
    public long unreadCount(UUID recipientUserId) {
        return jdbc.sql("select count(*) from notification where recipient_user_id = :to and read_at is null "
                + "and deleted_at is null")
            .param("to", recipientUserId).query(Long.class).single();
    }

    @Override
    public boolean markRead(UUID id, UUID recipientUserId, Instant now) {
        int n = jdbc.sql("update notification set read_at = coalesce(read_at, :now) "
                + "where id = :id and recipient_user_id = :to and deleted_at is null")
            .param("id", id).param("to", recipientUserId).param("now", odt(now)).update();
        return n == 1;
    }

    @Override
    public void markAllRead(UUID recipientUserId, Instant now) {
        jdbc.sql("update notification set read_at = :now where recipient_user_id = :to and read_at is null")
            .param("to", recipientUserId).param("now", odt(now)).update();
    }

    @Override
    public boolean delete(UUID id, UUID recipientUserId, Instant now) {
        return jdbc.sql("""
                update notification set deleted_at = :now, read_at = coalesce(read_at, :now)
                where id = :id and recipient_user_id = :to and deleted_at is null
                """)
            .param("id", id).param("to", recipientUserId).param("now", odt(now)).update() == 1;
    }

    @Override
    public void deleteRead(UUID recipientUserId, Instant now) {
        jdbc.sql("""
                update notification set deleted_at = :now
                where recipient_user_id = :to and read_at is not null and deleted_at is null
                """)
            .param("to", recipientUserId).param("now", odt(now)).update();
    }

    @Override
    public void retract(UUID serviceId, java.util.Collection<NotificationKind> kinds, Instant now) {
        jdbc.sql("""
                update notification set deleted_at = :now, read_at = coalesce(read_at, :now)
                where service_id = :s and kind in (:kinds) and deleted_at is null
                """)
            .param("s", serviceId).param("kinds", kinds.stream().map(Enum::name).toList())
            .param("now", odt(now)).update();
    }

    @Override
    public void retractByKey(String dedupeKey, Instant now) {
        jdbc.sql("""
                update notification set deleted_at = :now, read_at = coalesce(read_at, :now)
                where dedupe_key = :key and deleted_at is null
                """)
            .param("key", dedupeKey).param("now", odt(now)).update();
    }

    private static OffsetDateTime odt(Instant i) {
        return i == null ? null : i.atOffset(ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime v = rs.getObject(column, OffsetDateTime.class);
        return v == null ? null : v.toInstant();
    }

    private static Notification notification(ResultSet rs, int n) throws SQLException {
        return new Notification(rs.getObject("id", UUID.class), rs.getObject("recipient_user_id", UUID.class),
            NotificationKind.valueOf(rs.getString("kind")), rs.getString("title"), rs.getString("body"),
            rs.getString("link"), rs.getObject("service_id", UUID.class), rs.getString("dedupe_key"),
            instant(rs, "created_at"), instant(rs, "read_at"));
    }
}
