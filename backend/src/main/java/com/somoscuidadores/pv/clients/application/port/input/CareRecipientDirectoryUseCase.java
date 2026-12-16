package com.somoscuidadores.pv.clients.application.port.input;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Consulta de personas atendidas para otros módulos (p. ej. programar servicios). */
public interface CareRecipientDirectoryUseCase {

    Optional<RecipientInfo> find(UUID recipientId);

    /** Correo del cliente para avisos, solo si tiene correo y ha dado su consentimiento; si no, vacío. */
    Optional<ClientContact> completionEmailContact(UUID clientId);

    /** Personas atendidas activas de clientes activos que coinciden con el texto (nombre o cliente). */
    List<RecipientInfo> search(String text, int limit);

    /**
     * @param address     dirección completa del servicio ("calle, CP localidad")
     * @param careNotes   dato de salud: solo se muestra a quien atiende o gestiona
     * @param schedulable la persona y su cliente están activos
     */
    record ClientContact(UUID clientId, String fullName, String email) {
    }

    record RecipientInfo(UUID id, String fullName, UUID clientId, String clientName, String address, String phone,
                         String careNotes, boolean schedulable) {
    }
}
