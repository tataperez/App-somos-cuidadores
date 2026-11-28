package com.somoscuidadores.pv.clients.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.clients.application.port.input.ManageClientsUseCase;
import com.somoscuidadores.pv.clients.application.port.output.ClientRepository;
import com.somoscuidadores.pv.clients.domain.exception.CareRecipientNotFoundException;
import com.somoscuidadores.pv.clients.domain.exception.ClientNotFoundException;
import com.somoscuidadores.pv.clients.domain.exception.ClientTaxIdAlreadyExistsException;
import com.somoscuidadores.pv.clients.domain.model.CareRecipient;
import com.somoscuidadores.pv.clients.domain.model.CareRecipientData;
import com.somoscuidadores.pv.clients.domain.model.Client;
import com.somoscuidadores.pv.clients.domain.model.ClientData;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ClientService implements ManageClientsUseCase {

    private static final String CLIENT = "CLIENTE";
    private static final String RECIPIENT = "PERSONA_ATENDIDA";

    private final ClientRepository clients;
    private final RecordAuditEventUseCase audit;
    private final Clock clock;

    public ClientService(ClientRepository clients, RecordAuditEventUseCase audit, Clock clock) {
        this.clients = clients;
        this.audit = audit;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResult<ClientSummary> search(String text, RecordStatus status, PageQuery page) {
        return clients.search(text == null || text.isBlank() ? null : text.strip(), status, page);
    }

    @Override
    @Transactional(readOnly = true)
    public ClientDetail get(UUID clientId) {
        return detail(load(clientId));
    }

    @Override
    @Transactional
    public ClientDetail create(ClientData data, Actor actor) {
        ensureTaxIdFree(data.taxId(), null);
        Client client = Client.create(data, clock.instant());
        clients.insert(client);
        record(actor, "CLIENTE_CREADO", CLIENT, client.id(), Changes.diff(Map.of(), data.auditFields(), Set.of()));
        return detail(client);
    }

    @Override
    @Transactional
    public ClientDetail update(UUID clientId, long expectedVersion, ClientData data, Actor actor) {
        Client current = load(clientId);
        ensureTaxIdFree(data.taxId(), clientId);
        Map<String, Object> changes = Changes.diff(current.data().auditFields(), data.auditFields(), Set.of());
        if (changes.isEmpty()) {
            return detail(current);
        }
        clients.update(current.withData(data), expectedVersion);
        record(actor, "CLIENTE_MODIFICADO", CLIENT, clientId, changes);
        return get(clientId);
    }

    @Override
    @Transactional
    public ClientDetail changeStatus(UUID clientId, RecordStatus status, Actor actor) {
        Client current = load(clientId);
        if (current.status() == status) {
            return detail(current);
        }
        clients.update(current.withStatus(status), current.version());
        record(actor, status == RecordStatus.ACTIVO ? "CLIENTE_REACTIVADO" : "CLIENTE_DESACTIVADO", CLIENT,
            clientId, Map.of());
        return get(clientId);
    }

    @Override
    @Transactional
    public ClientDetail addRecipient(UUID clientId, RecipientInput input, Actor actor) {
        load(clientId);
        CareRecipientData data = input.validated(today());
        CareRecipient recipient = CareRecipient.create(clientId, data, clock.instant());
        clients.insertRecipient(recipient);
        record(actor, "PERSONA_ATENDIDA_CREADA", RECIPIENT, recipient.id(),
            withClient(clientId, Changes.diff(Map.of(), data.auditFields(), CareRecipientData.SENSITIVE_FIELDS)));
        return get(clientId);
    }

    @Override
    @Transactional
    public ClientDetail updateRecipient(UUID clientId, UUID recipientId, long expectedVersion, RecipientInput input,
                                        Actor actor) {
        CareRecipient current = loadRecipient(clientId, recipientId);
        CareRecipientData data = input.validated(today());
        Map<String, Object> changes = Changes.diff(current.data().auditFields(), data.auditFields(),
            CareRecipientData.SENSITIVE_FIELDS);
        if (!changes.isEmpty()) {
            clients.updateRecipient(current.withData(data), expectedVersion);
            record(actor, "PERSONA_ATENDIDA_MODIFICADA", RECIPIENT, recipientId, withClient(clientId, changes));
        }
        return get(clientId);
    }

    @Override
    @Transactional
    public ClientDetail changeRecipientStatus(UUID clientId, UUID recipientId, RecordStatus status, Actor actor) {
        CareRecipient current = loadRecipient(clientId, recipientId);
        if (current.status() != status) {
            clients.updateRecipient(current.withStatus(status), current.version());
            record(actor, status == RecordStatus.ACTIVO ? "PERSONA_ATENDIDA_REACTIVADA" : "PERSONA_ATENDIDA_DESACTIVADA",
                RECIPIENT, recipientId, withClient(clientId, Map.of()));
        }
        return get(clientId);
    }

    private Client load(UUID id) {
        return clients.findById(id).orElseThrow(ClientNotFoundException::new);
    }

    private CareRecipient loadRecipient(UUID clientId, UUID recipientId) {
        load(clientId);
        return clients.findRecipient(clientId, recipientId).orElseThrow(CareRecipientNotFoundException::new);
    }

    private ClientDetail detail(Client c) {
        return new ClientDetail(c, clients.recipientsOf(c.id()));
    }

    private void ensureTaxIdFree(String taxId, UUID excludeId) {
        if (taxId != null && clients.taxIdUsedByAnother(taxId, excludeId)) {
            throw new ClientTaxIdAlreadyExistsException();
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static Map<String, Object> withClient(UUID clientId, Map<String, Object> changes) {
        Map<String, Object> m = Changes.fields("cliente", clientId.toString());
        m.putAll(changes);
        return m;
    }

    private void record(Actor actor, String action, String entity, UUID id, Map<String, Object> changes) {
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, entity, id.toString(), changes,
            actor.ipAddress()));
    }
}
