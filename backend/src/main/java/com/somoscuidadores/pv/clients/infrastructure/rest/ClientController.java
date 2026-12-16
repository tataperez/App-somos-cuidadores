package com.somoscuidadores.pv.clients.infrastructure.rest;

import com.somoscuidadores.pv.clients.application.port.input.ManageClientsUseCase;
import com.somoscuidadores.pv.clients.application.port.input.ManageClientsUseCase.ClientDetail;
import com.somoscuidadores.pv.clients.application.port.input.ManageClientsUseCase.ClientSummary;
import com.somoscuidadores.pv.clients.application.port.input.ManageClientsUseCase.RecipientInput;
import com.somoscuidadores.pv.clients.domain.model.CareRecipient;
import com.somoscuidadores.pv.clients.domain.model.ClientData;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestVersion;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/clients")
@PreAuthorize("hasAuthority('CLIENTES_GESTIONAR')")
@Tag(name = "Clientes", description = "Clientes (quien contrata) y personas atendidas")
class ClientController {

    private final ManageClientsUseCase clients;

    ClientController(ManageClientsUseCase clients) {
        this.clients = clients;
    }

    // ------------------------------------------------------------------ DTO

    /** {@code notifyCompletionEmail}: el cliente ha pedido un correo al finalizar cada servicio (por defecto, no). */
    record ClientRequest(String fullName, String taxId, String email, String phone, String billingAddress,
                         String notes, Boolean notifyCompletionEmail, Long version) {

        ClientData toData() {
            return ClientData.of(fullName, taxId, email, phone, billingAddress, notes,
                Boolean.TRUE.equals(notifyCompletionEmail));
        }
    }

    record RecipientRequest(String fullName, LocalDate birthDate, String phone, String address, String postalCode,
                            String city, String careNotes, Long version) {

        RecipientInput toInput() {
            return new RecipientInput(fullName, birthDate, phone, address, postalCode, city, careNotes);
        }
    }

    record StatusRequest(@NotNull(message = "Indica el estado") RecordStatus status) {
    }

    record RecipientResponse(UUID id, String fullName, LocalDate birthDate, String phone, String address,
                             String postalCode, String city, String careNotes, RecordStatus status, long version) {

        static RecipientResponse from(CareRecipient r) {
            var d = r.data();
            return new RecipientResponse(r.id(), d.fullName(), d.birthDate(), d.phone(), d.address(), d.postalCode(),
                d.city(), d.careNotes(), r.status(), r.version());
        }
    }

    record ClientResponse(UUID id, String fullName, String taxId, String email, String phone, String billingAddress,
                          String notes, boolean notifyCompletionEmail, RecordStatus status, Instant createdAt,
                          long version, List<RecipientResponse> recipients) {

        static ClientResponse from(ClientDetail detail) {
            var c = detail.client();
            var d = c.data();
            return new ClientResponse(c.id(), d.fullName(), d.taxId(), d.email(), d.phone(), d.billingAddress(),
                d.notes(), d.notifyCompletionEmail(), c.status(), c.createdAt(), c.version(),
                detail.recipients().stream().map(RecipientResponse::from).toList());
        }
    }

    // ------------------------------------------------------------------ endpoints

    @GetMapping
    @Operation(summary = "Busca clientes por nombre, NIF, correo, teléfono o nombre de la persona atendida")
    PageResult<ClientSummary> search(@RequestParam(required = false) String q,
                                     @RequestParam(required = false) RecordStatus status,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "20") int size) {
        return clients.search(q, status, new PageQuery(page, size));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Ficha del cliente con sus personas atendidas")
    ClientResponse get(@PathVariable UUID id) {
        return ClientResponse.from(clients.get(id));
    }

    @PostMapping
    @Operation(summary = "Da de alta un cliente")
    ResponseEntity<ClientResponse> create(@RequestBody ClientRequest body, @AuthenticationPrincipal Jwt jwt,
                                          HttpServletRequest request) {
        ClientResponse created = ClientResponse.from(clients.create(body.toData(), RequestActor.of(jwt, request)));
        return ResponseEntity.created(URI.create("/api/v1/clients/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Modifica los datos del cliente (requiere la versión leída)")
    ClientResponse update(@PathVariable UUID id, @RequestBody ClientRequest body, @AuthenticationPrincipal Jwt jwt,
                          HttpServletRequest request) {
        return ClientResponse.from(clients.update(id, RequestVersion.required(body.version()), body.toData(),
            RequestActor.of(jwt, request)));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Activa o desactiva el cliente (no se borra)")
    ClientResponse changeStatus(@PathVariable UUID id, @Valid @RequestBody StatusRequest body,
                                @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ClientResponse.from(clients.changeStatus(id, body.status(), RequestActor.of(jwt, request)));
    }

    @PostMapping("/{id}/recipients")
    @Operation(summary = "Añade una persona atendida al cliente")
    ResponseEntity<ClientResponse> addRecipient(@PathVariable UUID id, @RequestBody RecipientRequest body,
                                                @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        return ResponseEntity.status(201).body(ClientResponse.from(
            clients.addRecipient(id, body.toInput(), RequestActor.of(jwt, request))));
    }

    @PutMapping("/{id}/recipients/{recipientId}")
    @Operation(summary = "Modifica una persona atendida (requiere la versión leída)")
    ClientResponse updateRecipient(@PathVariable UUID id, @PathVariable UUID recipientId,
                                   @RequestBody RecipientRequest body, @AuthenticationPrincipal Jwt jwt,
                                   HttpServletRequest request) {
        return ClientResponse.from(clients.updateRecipient(id, recipientId, RequestVersion.required(body.version()),
            body.toInput(), RequestActor.of(jwt, request)));
    }

    @PatchMapping("/{id}/recipients/{recipientId}/status")
    @Operation(summary = "Activa o desactiva una persona atendida")
    ClientResponse changeRecipientStatus(@PathVariable UUID id, @PathVariable UUID recipientId,
                                         @Valid @RequestBody StatusRequest body, @AuthenticationPrincipal Jwt jwt,
                                         HttpServletRequest request) {
        return ClientResponse.from(clients.changeRecipientStatus(id, recipientId, body.status(),
            RequestActor.of(jwt, request)));
    }
}
