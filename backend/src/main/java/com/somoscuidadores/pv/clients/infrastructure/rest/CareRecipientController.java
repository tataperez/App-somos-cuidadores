package com.somoscuidadores.pv.clients.infrastructure.rest;

import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Buscador de personas atendidas para programar servicios (sin notas de salud). */
@RestController
@RequestMapping("/api/v1/care-recipients")
@PreAuthorize("hasAnyAuthority('SERVICIOS_GESTIONAR', 'CLIENTES_GESTIONAR')")
@Tag(name = "Clientes")
class CareRecipientController {

    private final CareRecipientDirectoryUseCase directory;

    CareRecipientController(CareRecipientDirectoryUseCase directory) {
        this.directory = directory;
    }

    record RecipientOption(UUID id, String fullName, UUID clientId, String clientName, String address) {
    }

    @GetMapping
    @Operation(summary = "Personas atendidas activas que coinciden con el texto (nombre o cliente)")
    List<RecipientOption> search(@RequestParam(required = false) String q,
                                 @RequestParam(defaultValue = "20") int limit) {
        return directory.search(q, limit).stream()
            .map(r -> new RecipientOption(r.id(), r.fullName(), r.clientId(), r.clientName(), r.address()))
            .toList();
    }
}
