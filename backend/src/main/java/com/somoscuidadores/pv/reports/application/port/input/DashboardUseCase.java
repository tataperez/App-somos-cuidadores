package com.somoscuidadores.pv.reports.application.port.input;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Resumen del panel de inicio de la oficina, calculado en el servidor (Europe/Madrid). */
public interface DashboardUseCase {

    /** Un servicio asignado se considera «sin fichar» si debía haber empezado hace más de estos minutos. */
    int NOT_CHECKED_IN_AFTER_MINUTES = 15;
    /** Un cobro aprobado se considera vencido pasados estos días sin cobrar del todo. */
    int OVERDUE_DAYS = 30;
    int LOAD_DAYS = 14;

    /** @param withMoney incluir cifras económicas (solo quien gestiona liquidaciones) */
    Dashboard dashboard(boolean withMoney);

    /**
     * @param today    servicios de hoy
     * @param upcoming próximos 7 días (hoy incluido, desde ahora)
     * @param reviews  pendientes de revisar o decidir
     * @param month    mes en curso hasta hoy
     * @param money    null si no se piden cifras económicas
     * @param load     carga de los próximos {@link #LOAD_DAYS} días
     */
    record Dashboard(LocalDate date, Today today, Upcoming upcoming, Reviews reviews, Month month, Money money,
                     List<DayLoad> load) {
    }

    /** Hoy (los cancelados aparte): sin asignar, asignados, en curso, realizados y asignados que no han fichado. */
    record Today(int total, int unassigned, int assigned, int inProgress, int done, int cancelled, int notCheckedIn) {
    }

    record Upcoming(int unassigned, int openOffers) {
    }

    record Reviews(int kmPending, int absencesPending, int settlementsDraft) {
    }

    /** @param withCheckIn realizados con entrada fichada por el trabajador; de ellos, {@code punctual} a su hora */
    record Month(int done, int realMinutes, int cancelled, int withCheckIn, int punctual) {
    }

    record Money(BigDecimal receivable, int overdueCount, BigDecimal overdueAmount, BigDecimal incomeMonth) {
    }

    record DayLoad(LocalDate day, int assigned, int unassigned, int done) {
    }
}
