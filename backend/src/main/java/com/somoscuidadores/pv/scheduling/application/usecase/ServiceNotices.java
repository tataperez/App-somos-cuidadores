package com.somoscuidadores.pv.scheduling.application.usecase;

import com.somoscuidadores.pv.shared.domain.model.ServiceCategory;
import com.somoscuidadores.pv.clients.application.port.input.CareRecipientDirectoryUseCase;
import com.somoscuidadores.pv.notifications.application.port.input.SendNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.input.SendNotificationsUseCase.Message;
import com.somoscuidadores.pv.notifications.application.port.input.SendNotificationsUseCase.ContactMessage;
import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import com.somoscuidadores.pv.scheduling.application.port.output.ServiceRepository;
import com.somoscuidadores.pv.scheduling.domain.model.Assignment;
import com.somoscuidadores.pv.scheduling.domain.model.AssignmentStatus;
import com.somoscuidadores.pv.scheduling.domain.model.CareService;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceExecution;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceTravel;
import com.somoscuidadores.pv.scheduling.domain.model.ServiceType;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase;
import com.somoscuidadores.pv.workers.application.port.input.WorkerDirectoryUseCase.WorkerInfo;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Avisos de servicios: a los trabajadores (disponible, confirmado, ya no disponible, cancelado) y a la oficina
 * (aceptado). Cada aviso lleva como clave la propuesta/asignación que lo origina, así nunca se duplica.
 * Las notas de salud no se incluyen nunca en los avisos.
 */
@Component
class ServiceNotices {

    private static final Locale ES = Locale.forLanguageTag("es-ES");
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE d 'de' MMMM", ES);
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("HH:mm", ES);
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("d/M 'a las' HH:mm", ES);
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy", ES);
    static final String WORKER_LINK = "/trabajador";

    private final SendNotificationsUseCase notifications;
    private final ServiceRepository services;
    private final CareRecipientDirectoryUseCase recipients;
    private final WorkerDirectoryUseCase workers;

    ServiceNotices(SendNotificationsUseCase notifications, ServiceRepository services,
                   CareRecipientDirectoryUseCase recipients, WorkerDirectoryUseCase workers) {
        this.notifications = notifications;
        this.services = services;
        this.recipients = recipients;
        this.workers = workers;
    }

    /** A cada trabajador al que se le ofrece el servicio. */
    void available(CareService s, Map<Assignment, WorkerInfo> proposals) {
        String body = offerDetails(s) + "\n\nSi puedes hacerlo, acéptalo en tu agenda: se asigna a la primera persona que "
            + "lo acepte.";
        proposals.forEach((p, w) -> notifications.send(user(w), new Message(NotificationKind.SERVICIO_DISPONIBLE,
            AVAILABLE_TITLE, body, WORKER_LINK, s.id(), "DISPONIBLE:" + p.id())));
    }

    static final String AVAILABLE_TITLE = "Nuevo servicio disponible - Somos Cuidadores";
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("EEEE dd/MM/yyyy", ES);

    /** Lo necesario para valorar el servicio y el desplazamiento (sin datos de salud). */
    String offerDetails(CareService s) {
        String type = services.findType(s.serviceTypeId()).map(ServiceType::name).orElse("Servicio");
        String person = recipients.find(s.careRecipientId())
            .map(CareRecipientDirectoryUseCase.RecipientInfo::fullName).orElse("");
        var start = s.schedule().start().atZone(BusinessTime.ZONE);
        String until = s.schedule().endOpen() ? " (fin abierto: lo marcas tú al finalizar)"
            : " a " + s.schedule().end().atZone(BusinessTime.ZONE).format(HOUR);
        return "Fecha: " + start.format(LONG_DATE) + "\n"
            + "Hora de recogida: " + start.format(HOUR) + until + "\n"
            + "Dirección de recogida: " + s.address() + "\n"
            + "Servicio: " + type + " · " + person;
    }

    /** Un trabajador aceptó: confirmación para él, aviso a la oficina y «ya no disponible» para el resto. */
    void accepted(CareService s, Assignment accepted, WorkerInfo worker, Instant at, List<Assignment> withdrawn) {
        // El correo/push «disponible» que aún no haya salido ya no tiene sentido
        notifications.cancelPending(s.id(), NotificationKind.SERVICIO_DISPONIBLE);
        String what = describe(s);
        notifications.send(user(worker), new Message(NotificationKind.SERVICIO_CONFIRMADO, "Servicio confirmado",
            "El servicio es tuyo: " + what + ".", WORKER_LINK, s.id(), "CONFIRMADO:" + accepted.id()));
        notifications.sendToOffice(new Message(NotificationKind.SERVICIO_ACEPTADO,
            worker.fullName() + " ha aceptado un servicio",
            what + ". Aceptado el " + at.atZone(BusinessTime.ZONE).format(WHEN) + ".",
            "/panel/servicios/" + s.id(), s.id(), "ACEPTADO:" + accepted.id()));
        noLongerAvailable(s, withdrawn, "este servicio acaba de ser asignado a otro trabajador");
    }

    /** La oficina asignó directamente: confirmación para el trabajador y «ya no disponible» para las propuestas. */
    void assignedByOffice(CareService s, Assignment assignment, WorkerInfo worker, List<Assignment> withdrawn) {
        notifications.cancelPending(s.id(), NotificationKind.SERVICIO_DISPONIBLE);
        notifications.send(user(worker), new Message(NotificationKind.SERVICIO_CONFIRMADO,
            "Te han asignado un servicio", describe(s) + ".", WORKER_LINK, s.id(), "CONFIRMADO:" + assignment.id()));
        noLongerAvailable(s, withdrawn, "este servicio acaba de ser asignado a otro trabajador");
    }

    /** Propuestas retiradas por la oficina. */
    void withdrawn(CareService s, List<Assignment> withdrawn) {
        notifications.cancelPending(s.id(), NotificationKind.SERVICIO_DISPONIBLE);
        noLongerAvailable(s, withdrawn, "lo ha retirado la oficina");
    }

    /** Se quita al trabajador asignado o se cancela el servicio: avisa a quien lo tenía o se lo habían ofrecido. */
    /** Un día de un periodo que se cancela o se queda sin trabajador: sus avisos pendientes ya no valen. */
    void dayWithdrawn(UUID serviceId) {
        notifications.cancelPending(serviceId, NotificationKind.SERVICIO_DISPONIBLE, NotificationKind.SERVICIO_CONFIRMADO);
        notifications.retract(serviceId, NotificationKind.SERVICIO_RECORDATORIO);
    }

    void removed(CareService s, Collection<Assignment> open, boolean cancelled) {
        notifications.cancelPending(s.id(), NotificationKind.SERVICIO_DISPONIBLE, NotificationKind.SERVICIO_CONFIRMADO);
        notifications.retract(s.id(), NotificationKind.SERVICIO_RECORDATORIO);
        String what = describe(s);
        Map<UUID, WorkerInfo> byId = workers.findAll(open.stream().map(Assignment::workerId).toList());
        for (Assignment a : open) {
            WorkerInfo w = byId.get(a.workerId());
            if (w == null) {
                continue;
            }
            if (a.status() == AssignmentStatus.ACTIVA) {
                notifications.send(user(w), new Message(NotificationKind.SERVICIO_CANCELADO,
                    cancelled ? "Servicio cancelado" : "Ya no tienes este servicio",
                    what + (cancelled ? " se ha cancelado." : ": la oficina te lo ha quitado de la agenda."),
                    WORKER_LINK, s.id(), (cancelled ? "CANCELADO:" : "QUITADO:") + a.id()));
            } else {
                notifications.send(user(w), noLonger(s, what, a, cancelled ? "se ha cancelado" : "lo ha retirado la oficina"));
            }
        }
    }

    /**
     * El día anterior: recordatorio al trabajador asignado (una vez por servicio, trabajador y hora; si cambia la
     * hora, la clave cambia y se envía el nuevo). Los traslados llevan recogida, destino y cliente.
     */
    void reminder(ServiceRepository.AssignedService a, WorkerInfo w) {
        var start = a.start().atZone(BusinessTime.ZONE);
        var end = a.end().atZone(BusinessTime.ZONE);
        String key = reminderKey(a.serviceId(), a.workerId(), a.start());
        if (a.category() == ServiceCategory.TRASLADO) {
            String phone = a.recipientPhone() == null || a.recipientPhone().isBlank() ? "" : " (tel. " + a.recipientPhone() + ")";
            String notes = a.instructions() == null || a.instructions().isBlank() ? ""
                : "\nIndicaciones: " + shorten(a.instructions(), 300);
            notifications.send(user(w), new Message(NotificationKind.SERVICIO_RECORDATORIO,
                "Recordatorio de traslado: mañana",
                "Fecha: " + start.format(DAY) + " (" + start.format(DATE) + ")\n"
                    + "Hora de recogida: " + start.format(HOUR) + "\n"
                    + "Recogida: " + a.address() + "\n"
                    + "Destino: " + (a.destination() == null || a.destination().isBlank() ? "sin indicar (consulta a la oficina)"
                        : a.destination()) + "\n"
                    + "Cliente: " + a.clientName() + " · Persona: " + a.recipientName() + phone + "\n"
                    + "Servicio: " + a.typeName() + notes,
                WORKER_LINK, a.serviceId(), key));
            return;
        }
        notifications.send(user(w), new Message(NotificationKind.SERVICIO_RECORDATORIO,
            "Recordatorio: mañana tienes un servicio",
            a.typeName() + " · " + a.recipientName() + " · " + start.format(DAY) + ", " + start.format(HOUR) + "–"
                + end.format(HOUR) + " · " + a.address() + ".",
            WORKER_LINK, a.serviceId(), key));
    }

    /** Clave del recordatorio: la consulta de recordatorios de la oficina la reconstruye igual. */
    static String reminderKey(UUID serviceId, UUID workerId, Instant start) {
        return "RECORDATORIO:" + serviceId + ":" + workerId + ":" + start;
    }

    /** El trabajador ya no puede hacer un servicio suyo: aviso a la oficina con el motivo. */
    void gaveUp(CareService s, Assignment gone, WorkerInfo worker) {
        notifications.cancelPending(s.id(), NotificationKind.SERVICIO_CONFIRMADO);
        notifications.retract(s.id(), NotificationKind.SERVICIO_RECORDATORIO);
        notifications.sendToOffice(new Message(NotificationKind.SERVICIO_DESISTIDO,
            worker.fullName() + " no puede realizar un servicio",
            describe(s) + ".\nMotivo: " + gone.responseNote() + "\nEl servicio vuelve a estar pendiente de asignar.",
            "/panel/servicios/" + s.id(), s.id(), "DESISTIDO:" + gone.id()));
    }

    /** La oficina cambió un servicio asignado: aviso al trabajador (cambio de horario o de otros datos). */
    void modified(CareService before, CareService after, WorkerInfo worker, boolean timeChanged, long version) {
        String what = describe(after);
        if (timeChanged) {
            notifications.retract(after.id(), NotificationKind.SERVICIO_RECORDATORIO);
            var old = before.schedule().start().atZone(BusinessTime.ZONE);
            notifications.send(user(worker), new Message(NotificationKind.SERVICIO_MODIFICADO, "Cambio de horario",
                what + ".\nAntes: " + old.format(DAY) + ", " + old.format(HOUR) + ".",
                WORKER_LINK, after.id(), "MODIFICADO:" + after.id() + ":" + version));
            return;
        }
        List<String> changed = new java.util.ArrayList<>();
        if (!java.util.Objects.equals(before.instructions(), after.instructions())) {
            changed.add("instrucciones");
        }
        if (!java.util.Objects.equals(before.destination(), after.destination())) {
            changed.add("destino");
        }
        if (!before.serviceTypeId().equals(after.serviceTypeId())) {
            changed.add("tipo de servicio");
        }
        if (changed.isEmpty()) {
            return;
        }
        notifications.send(user(worker), new Message(NotificationKind.SERVICIO_MODIFICADO, "Servicio modificado",
            what + ".\nHa cambiado: " + String.join(", ", changed) + ". Revisa los detalles en tu agenda.",
            WORKER_LINK, after.id(), "MODIFICADO:" + after.id() + ":" + version));
    }

    private static String shorten(String text, int max) {
        String t = text.strip();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    /**
     * El trabajador finalizó el servicio: aviso a la oficina (app y push) y, si el cliente lo pidió, correo al cliente.
     * La clave es el servicio, así una repetición nunca duplica el aviso.
     */
    void completed(CareService s, WorkerInfo worker, ServiceExecution e, ServiceTravel travel) {
        var recipient = recipients.find(s.careRecipientId());
        String person = recipient.map(CareRecipientDirectoryUseCase.RecipientInfo::fullName).orElse("");
        String client = recipient.map(CareRecipientDirectoryUseCase.RecipientInfo::clientName).orElse("");
        var end = e.actualEnd().atZone(BusinessTime.ZONE);
        String date = end.format(DATE);
        String hour = end.format(HOUR);
        String duration = duration(e.actualMinutes());
        String ref = reference(s.id());
        String offline = e.endSyncedAt() == null ? ""
            : " Registrado sin conexión; recibido a las " + e.endSyncedAt().atZone(BusinessTime.ZONE).format(HOUR) + ".";
        notifications.sendToOffice(new Message(NotificationKind.SERVICIO_FINALIZADO, "Servicio finalizado",
            "El trabajador " + worker.fullName() + " ha completado el servicio de " + person
                + (client.isBlank() || client.equals(person) ? "" : " (cliente: " + client + ")")
                + " el día " + date + " a las " + hour + ". Duración real: " + duration + ". Servicio " + ref + "."
                + travelSummary(travel) + offline,
            "/panel/servicios/" + s.id(), s.id(), "FINALIZADO:" + s.id()));
        recipient.flatMap(r -> recipients.completionEmailContact(r.clientId())).ifPresent(c ->
            notifications.emailContact(new ContactMessage(c.email(), c.fullName(), "Servicio finalizado",
                worker.fullName() + " ha finalizado el servicio de " + person + " el día " + date + " a las " + hour
                    + " (hora de Madrid). Inicio: " + e.actualStart().atZone(BusinessTime.ZONE).format(HOUR)
                    + ". Duración: " + duration + ".\nReferencia del servicio: " + ref + ".",
                s.id(), "FINALIZADO:" + s.id())));
    }

    /** El trabajador llegó al punto de recogida: aviso a la oficina (app y push). */
    void arrived(CareService s, WorkerInfo worker, ServiceTravel t) {
        String person = recipients.find(s.careRecipientId())
            .map(CareRecipientDirectoryUseCase.RecipientInfo::fullName).orElse("");
        notifications.sendToOffice(new Message(NotificationKind.SERVICIO_LLEGADA, "Llegada al servicio",
            worker.fullName() + " ha llegado al servicio de " + person + " a las "
                + t.arrivedAt().atZone(BusinessTime.ZONE).format(HOUR) + "." + travelSummary(t) + " Servicio "
                + reference(s.id()) + ".",
            "/panel/servicios/" + s.id(), s.id(), "LLEGADA:" + s.id()));
    }

    /** " Desplazamiento: 25 min." o vacío si no hubo desplazamiento registrado. */
    static String travelSummary(ServiceTravel t) {
        if (t == null) {
            return "";
        }
        return " Desplazamiento: " + (t.travelMinutes() == null ? "sin llegada registrada" : duration(t.travelMinutes())) + ".";
    }

    /** "1 h 30 min", "45 min". */
    static String duration(Long minutes) {
        if (minutes == null) {
            return "—";
        }
        long h = minutes / 60;
        long m = minutes % 60;
        return h == 0 ? m + " min" : m == 0 ? h + " h" : h + " h " + m + " min";
    }

    /** Referencia corta y legible del servicio (primeros 8 caracteres de su identificador). */
    static String reference(UUID id) {
        return id.toString().substring(0, 8).toUpperCase(Locale.ROOT);
    }

    private void noLongerAvailable(CareService s, List<Assignment> withdrawn, String why) {
        if (withdrawn.isEmpty()) {
            return;
        }
        String what = describe(s);
        Map<UUID, WorkerInfo> byId = workers.findAll(withdrawn.stream().map(Assignment::workerId).toList());
        for (Assignment a : withdrawn) {
            WorkerInfo w = byId.get(a.workerId());
            if (w != null) {
                notifications.send(user(w), noLonger(s, what, a, why));
            }
        }
    }

    private static Message noLonger(CareService s, String what, Assignment a, String why) {
        return new Message(NotificationKind.SERVICIO_NO_DISPONIBLE, "Servicio ya no disponible",
            what + ": " + why + ".", WORKER_LINK, s.id(), "NO_DISPONIBLE:" + a.id());
    }

    /** "Aseo · Dolores Pérez · martes 1 de diciembre, 10:00–12:00" (sin datos de salud). */
    String describe(CareService s) {
        String type = services.findType(s.serviceTypeId()).map(ServiceType::name).orElse("Servicio");
        String person = recipients.find(s.careRecipientId())
            .map(CareRecipientDirectoryUseCase.RecipientInfo::fullName).orElse("");
        var start = s.schedule().start().atZone(BusinessTime.ZONE);
        var end = s.schedule().end().atZone(BusinessTime.ZONE);
        String hours = s.schedule().endOpen() ? "recogida a las " + start.format(HOUR) + " (fin abierto)"
            : start.format(HOUR) + "–" + end.format(HOUR);
        return type + " · " + person + " · " + start.format(DAY) + ", " + hours;
    }

    private static List<UUID> user(WorkerInfo w) {
        return w.userId() == null ? List.of() : List.of(w.userId());
    }
}
