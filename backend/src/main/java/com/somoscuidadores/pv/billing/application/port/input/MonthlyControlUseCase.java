package com.somoscuidadores.pv.billing.application.port.input;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Control de servicios de un periodo (normalmente un mes): realizados y cancelados, horas reales, km y, solo para
 * quien gestiona liquidaciones, el importe facturable según la tarifa aplicable. Desglose por grupo de servicio,
 * cliente, trabajador y tipo; histórico por meses; y para los servicios de casas, el consolidado semanal y por casa
 * con el historial de visitas. Cada servicio cuenta una sola vez.
 */
public interface MonthlyControlUseCase {

    int MAX_DAYS = 366;
    int MAX_VISITS = 1000;

    /** @param includeMoney false: sin importes (información solo operativa) */
    ControlReport control(ControlQuery query, boolean includeMoney);

    /** Filtros opcionales: cliente, trabajador y grupo de servicio. */
    record ControlQuery(LocalDate from, LocalDate to, UUID clientId, UUID workerId, ServiceCategory category) {
    }

    /**
     * @param minutes  horas reales trabajadas (en minutos)
     * @param km       km del trabajador en esos servicios
     * @param billable importe facturable al cliente (nulo sin permiso económico)
     */
    record Figures(int done, int cancelled, int minutes, BigDecimal km, BigDecimal billable) {
    }

    record Row(String key, String name, Figures figures) {
    }

    /** @param withoutRate servicios realizados sin tarifa vigente (cuentan 0 € hasta que se cree) */
    record ControlReport(LocalDate from, LocalDate to, boolean includesMoney, Figures totals, int withoutRate,
                         List<Row> categories, List<Row> clients, List<Row> workers, List<Row> types,
                         List<Row> months, Houses houses) {
    }

    /**
     * Servicios de casas: cada visita es un registro; aquí se consolidan sin contar nada dos veces.
     *
     * @param weeks  por semana (lunes) y trabajador: casas distintas, visitas, horas y km
     * @param byHouse por casa (persona atendida): visitas, horas y trabajadores distintos
     * @param visitList historial de visitas (hasta {@link #MAX_VISITS})
     */
    record Houses(int houses, int visits, int minutes, BigDecimal km, List<WeekRow> weeks, List<HouseRow> byHouse,
                  List<Visit> visitList, boolean truncated) {
    }

    record WeekRow(LocalDate weekStart, UUID workerId, String workerName, int houses, int visits, int minutes,
                   BigDecimal km) {
    }

    record HouseRow(UUID recipientId, String recipientName, String address, String clientName, int visits,
                    int minutes, int workers) {
    }

    record Visit(UUID serviceId, Instant start, Instant actualStart, Instant actualEnd, String workerName,
                 String recipientName, String address, int minutes, BigDecimal km) {
    }
}
