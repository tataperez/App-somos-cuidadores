package com.somoscuidadores.pv.clients.application.usecase;

import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase;
import com.somoscuidadores.pv.clients.application.port.output.ClientRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CareRecipientDirectoryService implements CareRecipientDirectoryUseCase {

    private static final int MAX_RESULTS = 50;

    private final ClientRepository clients;

    public CareRecipientDirectoryService(ClientRepository clients) {
        this.clients = clients;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<RecipientInfo> find(UUID recipientId) {
        return clients.recipientInfo(recipientId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecipientInfo> search(String text, int limit) {
        return clients.searchRecipientInfo(text, Math.max(1, Math.min(limit, MAX_RESULTS)));
    }
}
