package com.somoscuidadores.pv.clients.infrastructure.persistence;

import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase.RecipientInfo;
import com.somoscuidadores.pv.clients.application.port.input.ManageClientsUseCase.ClientSummary;
import com.somoscuidadores.pv.clients.application.port.output.ClientRepository;
import com.somoscuidadores.pv.clients.domain.model.CareRecipient;
import com.somoscuidadores.pv.clients.domain.model.CareRecipientData;
import com.somoscuidadores.pv.clients.domain.model.Client;
import com.somoscuidadores.pv.clients.domain.model.ClientData;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.shared.infrastructure.persistence.SqlSearch;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class JdbcClientRepository implements ClientRepository {

    private static final String CLIENT_COLUMNS =
        "c.id, c.full_name, c.tax_id, c.email, c.phone, c.billing_address, c.notes, c.notify_completion_email, c.status, "
        + "c.created_at, c.version";
    private static final String RECIPIENT_COLUMNS =
        "id, client_id, full_name, birth_date, phone, address, postal_code, city, care_notes, status, created_at, version";

    private final JdbcClient jdbc;

    JdbcClientRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public PageResult<ClientSummary> search(String text, RecordStatus status, PageQuery page) {
        String where = """
            where (cast(:status as varchar) is null or c.status = :status)
              and (cast(:q as varchar) is null
                   or unaccent_lower(c.full_name) like :q or unaccent_lower(coalesce(c.email, '')) like :q
                   or c.tax_id like upper(:raw) or replace(coalesce(c.phone, ''), '+', '') like :raw
                   or exists (select 1 from care_recipient r where r.client_id = c.id
                              and unaccent_lower(r.full_name) like :q))
            """;
        String q = SqlSearch.likePattern(text);
        String raw = text == null ? null : "%" + text.replaceAll("[\\s.+-]", "") + "%";
        String st = status == null ? null : status.name();
        long total = jdbc.sql("select count(*) from client c " + where)
            .param("status", st).param("q", q).param("raw", raw)
            .query(Long.class).single();
        List<ClientSummary> rows = jdbc.sql("""
                select c.id, c.full_name, c.tax_id, c.email, c.phone, c.status,
                       (select count(*) from care_recipient r where r.client_id = c.id and r.status = 'ACTIVO') as active
                from client c
                """ + where + " order by lower(c.full_name), c.id limit :limit offset :offset")
            .param("status", st).param("q", q).param("raw", raw)
            .param("limit", page.size()).param("offset", page.offset())
            .query((rs, n) -> new ClientSummary(rs.getObject("id", UUID.class), rs.getString("full_name"),
                rs.getString("tax_id"), rs.getString("email"), rs.getString("phone"),
                RecordStatus.valueOf(rs.getString("status")), rs.getInt("active")))
            .list();
        return PageResult.of(rows, page, total);
    }

    @Override
    public Optional<Client> findById(UUID id) {
        return jdbc.sql("select " + CLIENT_COLUMNS + " from client c where c.id = :id")
            .param("id", id).query(JdbcClientRepository::client).optional();
    }

    @Override
    public boolean taxIdUsedByAnother(String taxId, UUID excludeClientId) {
        return jdbc.sql("select exists (select 1 from client where tax_id = :t and (cast(:ex as uuid) is null or id <> :ex))")
            .param("t", taxId).param("ex", excludeClientId).query(Boolean.class).single();
    }

    @Override
    public void insert(Client c) {
        ClientData d = c.data();
        jdbc.sql("""
                insert into client (id, full_name, tax_id, email, phone, billing_address, notes, notify_completion_email,
                                    status, created_at, updated_at, version)
                values (:id, :name, :tax, :email, :phone, :addr, :notes, :notify, :status, :at, :at, 0)
                """)
            .param("notify", d.notifyCompletionEmail())
            .param("id", c.id()).param("name", d.fullName()).param("tax", d.taxId()).param("email", d.email())
            .param("phone", d.phone()).param("addr", d.billingAddress()).param("notes", d.notes())
            .param("status", c.status().name()).param("at", Timestamp.from(c.createdAt()))
            .update();
    }

    @Override
    public void update(Client c, long expectedVersion) {
        ClientData d = c.data();
        int n = jdbc.sql("""
                update client set full_name = :name, tax_id = :tax, email = :email, phone = :phone,
                       billing_address = :addr, notes = :notes, notify_completion_email = :notify,
                       status = :status, updated_at = now(),
                       version = version + 1
                where id = :id and version = :version
                """)
            .param("id", c.id()).param("version", expectedVersion).param("name", d.fullName())
            .param("tax", d.taxId()).param("email", d.email()).param("phone", d.phone())
            .param("addr", d.billingAddress()).param("notes", d.notes()).param("status", c.status().name())
            .param("notify", d.notifyCompletionEmail())
            .update();
        requireOne(n);
    }

    @Override
    public List<CareRecipient> recipientsOf(UUID clientId) {
        return jdbc.sql("select " + RECIPIENT_COLUMNS
                + " from care_recipient where client_id = :c order by status, lower(full_name)")
            .param("c", clientId).query(JdbcClientRepository::recipient).list();
    }

    @Override
    public Optional<CareRecipient> findRecipient(UUID clientId, UUID recipientId) {
        return jdbc.sql("select " + RECIPIENT_COLUMNS + " from care_recipient where id = :id and client_id = :c")
            .param("id", recipientId).param("c", clientId).query(JdbcClientRepository::recipient).optional();
    }

    @Override
    public void insertRecipient(CareRecipient r) {
        CareRecipientData d = r.data();
        jdbc.sql("""
                insert into care_recipient (id, client_id, full_name, birth_date, phone, address, postal_code, city,
                                            care_notes, status, created_at, updated_at, version)
                values (:id, :client, :name, :birth, :phone, :addr, :cp, :city, :notes, :status, :at, :at, 0)
                """)
            .param("id", r.id()).param("client", r.clientId()).param("name", d.fullName())
            .param("birth", d.birthDate()).param("phone", d.phone()).param("addr", d.address())
            .param("cp", d.postalCode()).param("city", d.city()).param("notes", d.careNotes())
            .param("status", r.status().name()).param("at", Timestamp.from(r.createdAt()))
            .update();
    }

    @Override
    public void updateRecipient(CareRecipient r, long expectedVersion) {
        CareRecipientData d = r.data();
        int n = jdbc.sql("""
                update care_recipient set full_name = :name, birth_date = :birth, phone = :phone, address = :addr,
                       postal_code = :cp, city = :city, care_notes = :notes, status = :status, updated_at = now(),
                       version = version + 1
                where id = :id and client_id = :client and version = :version
                """)
            .param("id", r.id()).param("client", r.clientId()).param("version", expectedVersion)
            .param("name", d.fullName()).param("birth", d.birthDate()).param("phone", d.phone())
            .param("addr", d.address()).param("cp", d.postalCode()).param("city", d.city())
            .param("notes", d.careNotes()).param("status", r.status().name())
            .update();
        requireOne(n);
    }

    private static final String RECIPIENT_INFO = """
        select r.id, r.full_name, r.client_id, c.full_name as client_name, r.address, r.postal_code, r.city,
               r.phone, r.care_notes, (r.status = 'ACTIVO' and c.status = 'ACTIVO') as schedulable
        from care_recipient r join client c on c.id = r.client_id
        """;

    @Override
    public Optional<RecipientInfo> recipientInfo(UUID recipientId) {
        return jdbc.sql(RECIPIENT_INFO + " where r.id = :id").param("id", recipientId)
            .query(JdbcClientRepository::recipientInfo).optional();
    }

    @Override
    public List<RecipientInfo> searchRecipientInfo(String text, int limit) {
        return jdbc.sql(RECIPIENT_INFO + """
                 where r.status = 'ACTIVO' and c.status = 'ACTIVO'
                   and (cast(:q as varchar) is null or unaccent_lower(r.full_name) like :q
                        or unaccent_lower(c.full_name) like :q)
                 order by lower(r.full_name) limit :limit
                """)
            .param("q", SqlSearch.likePattern(text)).param("limit", limit)
            .query(JdbcClientRepository::recipientInfo).list();
    }

    private static RecipientInfo recipientInfo(ResultSet rs, int n) throws SQLException {
        // «Calle, CP Localidad, Provincia» (la provincia sale del código postal: mejores rutas en el País Vasco)
        String address = com.somoscuidadores.pv.shared.domain.model.SpanishProvince.fullAddress(rs.getString("address"),
            rs.getString("postal_code"), rs.getString("city"));
        return new RecipientInfo(rs.getObject("id", UUID.class), rs.getString("full_name"),
            rs.getObject("client_id", UUID.class), rs.getString("client_name"), address, rs.getString("phone"),
            rs.getString("care_notes"), rs.getBoolean("schedulable"));
    }

    private static void requireOne(int updated) {
        if (updated != 1) {
            throw new OptimisticLockingFailureException("versión desactualizada");
        }
    }

    private static Client client(ResultSet rs, int n) throws SQLException {
        return new Client(rs.getObject("id", UUID.class),
            new ClientData(rs.getString("full_name"), rs.getString("tax_id"), rs.getString("email"),
                rs.getString("phone"), rs.getString("billing_address"), rs.getString("notes"),
                rs.getBoolean("notify_completion_email")),
            RecordStatus.valueOf(rs.getString("status")), rs.getTimestamp("created_at").toInstant(),
            rs.getLong("version"));
    }

    private static CareRecipient recipient(ResultSet rs, int n) throws SQLException {
        return new CareRecipient(rs.getObject("id", UUID.class), rs.getObject("client_id", UUID.class),
            new CareRecipientData(rs.getString("full_name"), rs.getObject("birth_date", LocalDate.class),
                rs.getString("phone"), rs.getString("address"), rs.getString("postal_code"), rs.getString("city"),
                rs.getString("care_notes")),
            RecordStatus.valueOf(rs.getString("status")), rs.getTimestamp("created_at").toInstant(),
            rs.getLong("version"));
    }
}
