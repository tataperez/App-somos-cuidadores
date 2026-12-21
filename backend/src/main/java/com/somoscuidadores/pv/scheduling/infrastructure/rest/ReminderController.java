package com.somoscuidadores.pv.scheduling.infrastructure.rest;

import com.somoscuidadores.pv.scheduling.application.port.input.ServiceRemindersUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ServiceRemindersUseCase.TransferReminder;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reminders")
@PreAuthorize("hasAuthority('SERVICIOS_GESTIONAR')")
@Tag(name = "Recordatorios")
class ReminderController {

    private final ServiceRemindersUseCase reminders;

    ReminderController(ServiceRemindersUseCase reminders) {
        this.reminders = reminders;
    }

    @GetMapping("/transfers")
    @Operation(summary = "Traslados de los próximos días y el estado de su recordatorio (enviado, programado...)")
    List<TransferReminder> transfers(@RequestParam(defaultValue = "14") int days) {
        return reminders.upcomingTransfers(days);
    }
}
