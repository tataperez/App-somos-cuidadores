package com.somoscuidadores.pv.billing.infrastructure.rest;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.billing.application.port.input.ManageRatesUseCase;
import com.somoscuidadores.pv.billing.application.port.input.ManageRatesUseCase.Holiday;
import com.somoscuidadores.pv.billing.application.port.input.ManageRatesUseCase.RateInput;
import com.somoscuidadores.pv.billing.application.port.input.ManageRatesUseCase.RateView;
import com.somoscuidadores.pv.billing.domain.model.Party;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestActor;
import com.somoscuidadores.pv.shared.infrastructure.rest.RequestVersion;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasAuthority('TARIFAS_GESTIONAR')")
@Tag(name = "Tarifas", description = "Tarifas de cliente y de trabajador, y festivos")
class RateController {

    private final ManageRatesUseCase rates;

    RateController(ManageRatesUseCase rates) {
        this.rates = rates;
    }

    /** @param weekendHourlyAmount precio por hora de sábados, domingos y festivos (opcional) */
    record RateRequest(Party party, UUID partyId, UUID serviceTypeId, ServiceCategory serviceCategory,
                       BigDecimal hourlyAmount, BigDecimal weekendHourlyAmount, BigDecimal perKmAmount,
                       BigDecimal nightPct, BigDecimal holidayPct, LocalDate validFrom, LocalDate validTo,
                       LocalDate effectiveFrom, Long version) {

        RateInput toInput() {
            return new RateInput(party, partyId, serviceTypeId, serviceCategory, hourlyAmount, weekendHourlyAmount,
                perKmAmount, nightPct, holidayPct, validFrom, validTo, effectiveFrom);
        }
    }

    record RateResponse(UUID id, Party party, UUID partyId, String partyName, UUID serviceTypeId, String typeName,
                        ServiceCategory serviceCategory, String categoryName, LocalDate usedUntil,
                        BigDecimal hourlyAmount, BigDecimal weekendHourlyAmount, BigDecimal perKmAmount,
                        BigDecimal nightPct, BigDecimal holidayPct, LocalDate validFrom, LocalDate validTo,
                        long version) {

        static RateResponse from(RateView v) {
            var r = v.rate();
            return new RateResponse(r.id(), r.party(), r.partyId(), v.partyName(), r.serviceTypeId(), v.typeName(),
                r.serviceCategory(), r.serviceCategory() == null ? null : r.serviceCategory().label(), v.usedUntil(),
                r.hourlyAmount(), r.weekendHourlyAmount(), r.perKmAmount(), r.nightPct(), r.holidayPct(), r.validFrom(), r.validTo(),
                r.version());
        }
    }

    record HolidayRequest(LocalDate day, String name) {
    }

    @GetMapping("/rates")
    @Operation(summary = "Tarifas de clientes (party=CLIENTE) o de trabajadores (party=TRABAJADOR)")
    List<RateResponse> list(@RequestParam Party party) {
        return rates.rates(party).stream().map(RateResponse::from).toList();
    }

    @PostMapping("/rates")
    @Operation(summary = "Crea una tarifa (409 tarifa-solapada si ya hay otra del mismo ámbito en esas fechas)")
    ResponseEntity<RateResponse> create(@RequestBody RateRequest body, @AuthenticationPrincipal Jwt jwt,
                                        HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(RateResponse.from(rates.create(body.toInput(), RequestActor.of(jwt, request))));
    }

    @PutMapping("/rates/{id}")
    @Operation(summary = "Cambia importes y vigencia. Si ya se aplicó a servicios realizados, los precios nuevos van "
        + "con effectiveFrom (otra tarifa desde esa fecha) y lo ya realizado no cambia")
    RateResponse update(@PathVariable UUID id, @RequestBody RateRequest body, @AuthenticationPrincipal Jwt jwt,
                        HttpServletRequest request) {
        return RateResponse.from(rates.update(id, RequestVersion.required(body.version()), body.toInput(),
            RequestActor.of(jwt, request)));
    }

    @GetMapping("/holidays")
    List<Holiday> holidays(@RequestParam int year) {
        if (year < 2000 || year > 2100) {
            throw new InvalidInputException("anio-invalido", "Año no válido.");
        }
        return rates.holidays(year);
    }

    @PostMapping("/holidays")
    @Operation(summary = "Marca un día como festivo (suplemento de festivos)")
    ResponseEntity<Holiday> addHoliday(@RequestBody HolidayRequest body, @AuthenticationPrincipal Jwt jwt,
                                       HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
            .body(rates.addHoliday(body.day(), body.name(), RequestActor.of(jwt, request)));
    }

    @DeleteMapping("/holidays/{day}")
    ResponseEntity<Void> removeHoliday(@PathVariable @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day,
                                       @AuthenticationPrincipal Jwt jwt, HttpServletRequest request) {
        rates.removeHoliday(day, RequestActor.of(jwt, request));
        return ResponseEntity.noContent().build();
    }
}
