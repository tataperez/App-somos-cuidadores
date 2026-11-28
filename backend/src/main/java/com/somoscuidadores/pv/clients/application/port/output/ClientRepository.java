package com.somoscuidadores.pv.clients.application.port.output;

import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase.RecipientInfo;
import com.somoscuidadores.pv.clients.application.port.input.ManageClientsUseCase.ClientSummary;
import com.somoscuidadores.pv.clients.domain.model.CareRecipient;
import com.somoscuidadores.pv.clients.domain.model.Client;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ClientRepository {

    PageResult<ClientSummary> search(String text, RecordStatus status, PageQuery page);

    Optional<Client> findById(UUID id);

    boolean taxIdUsedByAnother(String taxId, UUID excludeClientId);

    void insert(Client client);

    /** Actualiza si la versión coincide; si no, lanza un error de modificación concurrente. */
    void update(Client client, long expectedVersion);

    List<CareRecipient> recipientsOf(UUID clientId);

    Optional<CareRecipient> findRecipient(UUID clientId, UUID recipientId);

    void insertRecipient(CareRecipient recipient);

    void updateRecipient(CareRecipient recipient, long expectedVersion);

    Optional<RecipientInfo> recipientInfo(UUID recipientId);

    List<RecipientInfo> searchRecipientInfo(String text, int limit);
}
