package com.somoscuidadores.pv.billing.application.port.input;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Estadísticas de ingresos, km y rentabilidad (permiso LIQUIDACIONES_GESTIONAR). Cada servicio realizado cuenta con
 * su importe liquidado si ya está en una liquidación y, si no, con el cálculo provisional.
 * Los ajustes manuales de las liquidaciones no se reparten por servicio: no entran en la rentabilidad.
 */
public interface FinanceReportUseCase {

    int MAX_DAYS = 366;

    FinanceReport report(LocalDate from, LocalDate to);

    /**
     * @param income    lo que se cobra a los clientes (tiempo + km)
     * @param cost      lo que se paga a los trabajadores (tiempo + km)
     * @param collected cobros recibidos de clientes con fecha en el periodo
     * @param paidOut   pagos hechos a trabajadores con fecha en el periodo
     * @param receivable pendiente de cobro hoy (cobros aprobados no pagados del todo)
     * @param provisional servicios aún no liquidados (importe calculado con las tarifas vigentes)
     * @param withoutRate servicios sin tarifa vigente (cuentan como 0 hasta que se cree)
     */
    record Totals(int services, int clientMinutes, int workerMinutes, BigDecimal income, BigDecimal timeIncome,
                  BigDecimal kmIncome, BigDecimal cost, BigDecimal margin, BigDecimal clientKm, BigDecimal workerKm,
                  BigDecimal collected, BigDecimal paidOut, BigDecimal receivable, int provisional, int withoutRate) {
    }

    record MonthRow(String month, int services, int clientMinutes, BigDecimal income, BigDecimal cost,
                    BigDecimal margin, BigDecimal clientKm, BigDecimal collected) {
    }

    record WorkerRow(UUID workerId, String workerName, int services, int workerMinutes, BigDecimal income,
                     BigDecimal cost, BigDecimal margin, BigDecimal workerKm) {
    }

    record ServiceRow(UUID serviceId, Instant start, String typeName, String recipientName, String clientName,
                      String workerName, int clientMinutes, BigDecimal clientKm, BigDecimal income, BigDecimal cost,
                      BigDecimal margin, boolean provisional) {
    }

    /** @param truncated true si hay más servicios de los que se listan (los totales sí los incluyen todos) */
    record FinanceReport(LocalDate from, LocalDate to, Totals totals, List<MonthRow> months, List<WorkerRow> workers,
                         List<ServiceRow> services, boolean truncated) {
    }
}
