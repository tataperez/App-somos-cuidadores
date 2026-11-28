package com.somoscuidadores.pv.mileage.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.mileage.domain.exception.KilometersAlreadyCalculatedException;
import com.somoscuidadores.pv.shared.domain.exception.InvalidInputException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class MileageRecordTest {

    static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    static final Route ROUTE = new Route(new BigDecimal("12.4"), Duration.ofMinutes(25), "prueba");

    static MileageRecord travel() {
        return MileageRecord.travel(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "Calle Luna 5",
            "Calle Sol 9", NOW);
    }

    @Test
    void travelStartsPendingAndIsNotBilledToTheClientByDefault() {
        MileageRecord r = travel();
        assertThat(r.status()).isEqualTo(MileageStatus.PENDIENTE);
        assertThat(r.effectiveKm()).isNull();
        assertThat(r.billableToClient()).isFalse();
        assertThat(r.payableToWorker()).isTrue();
        assertThat(r.canBeCalculated()).isTrue();
    }

    @Test
    void calculatedKmAreUsedUntilTheOfficeAuthorizesOthersAndThenNeverChange() {
        MileageRecord calc = travel().calculated(ROUTE, NOW);
        assertThat(calc.status()).isEqualTo(MileageStatus.CALCULADO);
        assertThat(calc.kmCalculated()).isEqualByComparingTo("12.40");
        assertThat(calc.travelMinutes()).isEqualTo(25);
        assertThat(calc.effectiveKm()).isEqualByComparingTo("12.40");
        assertThatThrownBy(() -> calc.calculated(ROUTE, NOW)).isInstanceOf(KilometersAlreadyCalculatedException.class);

        MileageRecord auth = calc.authorize(new BigDecimal("10.555"), "Cuentakilómetros", UUID.randomUUID(), NOW);
        assertThat(auth.status()).isEqualTo(MileageStatus.AUTORIZADO);
        assertThat(auth.effectiveKm()).isEqualByComparingTo("10.56"); // redondeo a 2 decimales
        assertThat(auth.kmCalculated()).isEqualByComparingTo("12.40"); // el cálculo se conserva
    }

    @Test
    void authorizationNeedsReasonAndValidKilometers() {
        MileageRecord r = travel();
        UUID by = UUID.randomUUID();
        assertThatThrownBy(() -> r.authorize(BigDecimal.TEN, " ", by, NOW)).isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> r.authorize(new BigDecimal("-1"), "motivo", by, NOW))
            .isInstanceOf(InvalidInputException.class).hasMessageContaining("entre 0 y 2000");
        assertThatThrownBy(() -> r.authorize(new BigDecimal("2000.01"), "motivo", by, NOW))
            .isInstanceOf(InvalidInputException.class);
        assertThatThrownBy(() -> r.authorize(null, "motivo", by, NOW)).isInstanceOf(InvalidInputException.class);
        // Entrada manual cuando no hay cálculo (alternativa al proveedor de mapas)
        assertThat(r.authorize(new BigDecimal("7"), "Sin mapas", by, NOW).effectiveKm()).isEqualByComparingTo("7.00");
    }

    @Test
    void kmDuringTheServiceAreDeclaredBilledAndPendingUntilAuthorized() {
        MileageRecord r = MileageRecord.duringService(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
            new BigDecimal("8.456"), NOW);
        assertThat(r.kind()).isEqualTo(MileageKind.SERVICIO);
        assertThat(r.kmDeclared()).isEqualByComparingTo("8.46");
        assertThat(r.status()).isEqualTo(MileageStatus.PENDIENTE);
        assertThat(r.billableToClient()).isTrue();
        assertThat(r.canBeCalculated()).isFalse();
        assertThat(r.withBillable(false).billableToClient()).isFalse();
    }

    @Test
    void calculationErrorIsKeptShort() {
        assertThat(travel().calculationFailed("x".repeat(500)).calculationError()).hasSize(200);
    }
}
