package com.somoscuidadores.pv.scheduling.domain.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.somoscuidadores.pv.scheduling.domain.model.GpsTrack.Point;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Filtros de calidad del GPS con coordenadas reales de Bilbao (Gran Vía, hacia el este). */
class GpsTrackTest {

    static final Instant T0 = Instant.parse("2026-12-21T08:00:00Z");
    static final double LAT = 43.2630;
    static final double LNG = -2.9350;
    /** Grados de longitud por cada 100 m a esta latitud. */
    static final double LNG_100M = 100 / (111_320 * Math.cos(Math.toRadians(LAT)));

    static Point p(int seconds, double lngSteps, double accuracy) {
        return new Point(T0.plusSeconds(seconds), LAT, LNG + lngSteps * LNG_100M, accuracy);
    }

    @Test
    void aSteadyTripAddsUpItsDistance() {
        List<Point> trip = new ArrayList<>();
        for (int i = 0; i <= 20; i++) {
            trip.add(p(i * 10, i, 8)); // 100 m cada 10 s = 36 km/h, 2 km en total
        }
        GpsTrack.Result r = GpsTrack.filter(null, trip, T0, T0.plusSeconds(600));
        assertThat(r.addedKm()).isCloseTo(2.0, within(0.01));
        assertThat(r.accepted()).hasSize(21);
        assertThat(r.rejected()).isZero();
        assertThat(r.gaps()).isZero();
        // El siguiente lote continúa desde el último punto aceptado
        GpsTrack.Result next = GpsTrack.filter(r.last(), List.of(p(210, 21, 8)), T0, T0.plusSeconds(600));
        assertThat(next.addedKm()).isCloseTo(0.1, within(0.002));
    }

    @Test
    void unreliablePointsDoNotCount() {
        Instant now = T0.plusSeconds(600);
        GpsTrack.Result r = GpsTrack.filter(null, List.of(
            p(0, 0, 8),
            p(10, 1, 120),               // precisión insuficiente
            p(20, 2, 8),
            p(25, 102, 8),               // salto imposible: 10 km en 5 s
            p(20, 2, 8),                 // duplicado (misma hora)
            p(30, 2.05, 8),              // temblor de 5 m: no suma
            p(40, 3, 8),
            new Point(T0.plusSeconds(50), 0, 0, 5),                    // coordenadas nulas
            new Point(T0.plusSeconds(60), Double.NaN, LNG, 5),         // dato erróneo
            new Point(T0.minusSeconds(600), LAT, LNG, 5),              // antes de iniciar el desplazamiento
            new Point(now.plusSeconds(600), LAT, LNG + 4 * LNG_100M, 5) // en el futuro
        ), T0, now);
        assertThat(r.addedKm()).isCloseTo(0.3, within(0.005));
        assertThat(r.accepted()).hasSize(3);
        assertThat(r.rejected()).isEqualTo(6);
    }

    @Test
    void aLongSilenceIsFlaggedSoTheOfficeReviewsIt() {
        GpsTrack.Result r = GpsTrack.filter(null, List.of(p(0, 0, 8), p(600, 50, 8)), T0, T0.plusSeconds(900));
        assertThat(r.gaps()).isEqualTo(1); // 10 min sin puntos (pantalla bloqueada)
        assertThat(r.addedKm()).isCloseTo(5.0, within(0.02));
    }

    @Test
    void travelStartsUpToThreeHoursBeforePickupAndArrivalComesAfterTheStart() {
        CareService s = new CareService(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
            ServiceSchedule.openEnded(LocalDate.parse("2026-12-21"), LocalTime.of(12, 0), null), "Gran Vía 1, Bilbao",
            null, ServiceStatus.ASIGNADO, null, null, null, T0, 0);
        Assignment a = Assignment.direct(s.id(), UUID.randomUUID(), UUID.randomUUID(), T0);
        Instant pickup = s.schedule().start();
        assertThatThrownBy(() -> ServiceTravel.start(s, a, null, pickup.minusSeconds(4 * 3600), null))
            .hasMessageContaining("3 horas");
        ServiceTravel t = ServiceTravel.start(s, a, null, pickup.minusSeconds(1800), null);
        ServiceTravel arrived = t.arrive(null, pickup.minusSeconds(300), null);
        assertThat(arrived.travelMinutes()).isEqualTo(25);
        assertThatThrownBy(() -> arrived.arrive(null, pickup, null)).hasMessageContaining("Ya registraste");
    }
}
