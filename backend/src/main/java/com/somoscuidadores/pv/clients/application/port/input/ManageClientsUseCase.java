package com.somoscuidadores.pv.clients.application.port.input;

import com.somoscuidadores.pv.clients.domain.model.CareRecipient;
import com.somoscuidadores.pv.clients.domain.model.CareRecipientData;
import com.somoscuidadores.pv.clients.domain.model.Client;
import com.somoscuidadores.pv.clients.domain.model.ClientData;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Gestión de clientes y personas atendidas (permiso CLIENTES_GESTIONAR). */
public interface ManageClientsUseCase {

    PageResult<ClientSummary> search(String text, RecordStatus status, PageQuery page);

    ClientDetail get(UUID clientId);

    ClientDetail create(ClientData data, Actor actor);

    /** @param expectedVersion versión que el usuario tenía en pantalla (bloqueo optimista). */
    ClientDetail update(UUID clientId, long expectedVersion, ClientData data, Actor actor);

    ClientDetail changeStatus(UUID clientId, RecordStatus status, Actor actor);

    ClientDetail addRecipient(UUID clientId, RecipientInput input, Actor actor);

    ClientDetail updateRecipient(UUID clientId, UUID recipientId, long expectedVersion, RecipientInput input,
                                 Actor actor);

    ClientDetail changeRecipientStatus(UUID clientId, UUID recipientId, RecordStatus status, Actor actor);

    record ClientSummary(UUID id, String fullName, String taxId, String email, String phone, RecordStatus status,
                         int activeRecipients) {
    }

    record ClientDetail(Client client, List<CareRecipient> recipients) {
    }

    /** Datos en bruto de la persona atendida; se validan con la fecha de hoy (Europe/Madrid). */
    record RecipientInput(String fullName, LocalDate birthDate, String phone, String address, String postalCode,
                          String city, String careNotes) {

        public CareRecipientData validated(LocalDate today) {
            return CareRecipientData.of(fullName, birthDate, phone, address, postalCode, city, careNotes, today);
        }
    }
}
