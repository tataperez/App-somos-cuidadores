package com.somoscuidadores.pv.reports.application.port.input;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Informe de actividad de un periodo (servicios cuyo inicio programado cae en él, Europe/Madrid).
 * <ul>
 *   <li>Programados: no cancelados. Realizados: estado REALIZADO (con horas reales).</li>
 *   <li>Minutos previstos y reales: de los realizados (reales sin redondear).</li>
 *   <li>Puntualidad: de los realizados con entrada fichada por el trabajador, los que entraron como mucho
 *       {@link #PUNCTUAL_MINUTES} min después de la hora; retraso medio = media de max(0, entrada − hora).</li>
 *   <li>Propuestas: aceptadas (con respuesta y no rechazadas) y rechazadas; tiempo medio desde la propuesta
 *       hasta la aceptación.</li>
 * </ul>
 */
public interface ActivityReportUseCase {

    int MAX_DAYS = 366;
    int PUNCTUAL_MINUTES = 10;
    int TOP_REASONS = 10;

    ActivityReport report(LocalDate from, LocalDate to);

    /** El mismo informe en CSV para Excel (separador ';', UTF-8 con BOM). */
    String csv(LocalDate from, LocalDate to);

    record ActivityReport(LocalDate from, LocalDate to, Totals totals, List<DayRow> days, List<TypeRow> types,
                          List<WorkerRow> workers, List<ClientRow> clients, List<ReasonRow> cancelReasons) {
    }

    /**
     * @param pending          programados que aún no están realizados
     * @param avgDelayMinutes  null si no hay fichajes
     * @param avgAcceptMinutes null si no hay propuestas aceptadas
     */
    record Totals(int scheduled, int done, int cancelled, int pending, int plannedMinutes, int realMinutes,
                  int withCheckIn, int punctual, Integer avgDelayMinutes, int officeRecorded, int offersAccepted,
                  int offersRejected, Integer avgAcceptMinutes) {
    }

    record DayRow(LocalDate day, int scheduled, int done, int cancelled, int realMinutes) {
    }

    record TypeRow(String typeName, int done, int realMinutes, int cancelled) {
    }

    record WorkerRow(UUID workerId, String workerName, int done, int realMinutes, int withCheckIn, int punctual,
                     Integer avgDelayMinutes, int offersAccepted, int offersRejected) {
    }

    record ClientRow(UUID clientId, String clientName, int done, int realMinutes, int cancelled) {
    }

    record ReasonRow(String reason, int count) {
    }
}
