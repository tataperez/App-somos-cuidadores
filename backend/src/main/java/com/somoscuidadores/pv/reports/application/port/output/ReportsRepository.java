package com.somoscuidadores.pv.reports.application.port.output;

import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.ClientRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.DayRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.ReasonRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.Totals;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.TypeRow;
import com.somoscuidadores.pv.reports.application.port.input.ActivityReportUseCase.WorkerRow;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase.DayLoad;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase.Reviews;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase.Today;
import com.somoscuidadores.pv.reports.application.port.input.DashboardUseCase.Upcoming;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Consultas agregadas de solo lectura. Los periodos son [from, to) en instantes y días de Europe/Madrid. */
public interface ReportsRepository {

    Today today(Instant dayStart, Instant dayEnd, Instant notCheckedInBefore);

    Upcoming upcoming(Instant from, Instant to);

    Reviews reviews(Instant kmFrom, Instant kmTo);

    List<DayLoad> load(LocalDate firstDay, LocalDate lastDay);

    Totals totals(Instant from, Instant to, int punctualMinutes);

    List<DayRow> days(LocalDate firstDay, LocalDate lastDay);

    List<TypeRow> types(Instant from, Instant to);

    List<WorkerRow> workers(Instant from, Instant to, int punctualMinutes);

    List<ClientRow> clients(Instant from, Instant to);

    List<ReasonRow> cancelReasons(Instant from, Instant to, int limit);
}
