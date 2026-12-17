package com.somoscuidadores.pv.workers.application.usecase;

import com.somoscuidadores.pv.audit.application.port.input.RecordAuditEventUseCase;
import com.somoscuidadores.pv.audit.domain.model.AuditEvent;
import com.somoscuidadores.pv.identity.application.port.input.CreateUserCommand;
import com.somoscuidadores.pv.identity.application.port.input.ManageUsersUseCase;
import com.somoscuidadores.pv.identity.application.port.input.UpdateUserCommand;
import com.somoscuidadores.pv.identity.application.port.input.UserView;
import com.somoscuidadores.pv.identity.domain.model.Role;
import com.somoscuidadores.pv.identity.domain.model.UserStatus;
import com.somoscuidadores.pv.notifications.application.port.input.EmailStatusQuery;
import com.somoscuidadores.pv.notifications.application.port.input.SendNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.input.SendNotificationsUseCase.Message;
import com.somoscuidadores.pv.notifications.domain.model.NotificationKind;
import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.Changes;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.workers.application.port.input.ManageAbsencesUseCase;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.WelcomeEmail;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.WelcomeResult;
import com.somoscuidadores.pv.workers.application.port.input.WorkerSelfServiceUseCase;
import com.somoscuidadores.pv.workers.application.port.output.WorkerRepository;
import com.somoscuidadores.pv.workers.domain.exception.AbsenceNotFoundException;
import com.somoscuidadores.pv.workers.domain.exception.AbsenceOverlapException;
import com.somoscuidadores.pv.workers.domain.exception.EmailNotConfiguredException;
import com.somoscuidadores.pv.workers.domain.exception.InactiveWorkerException;
import com.somoscuidadores.pv.workers.domain.exception.QualificationNotFoundException;
import com.somoscuidadores.pv.workers.domain.exception.WorkerAlreadyHasAccessException;
import com.somoscuidadores.pv.workers.domain.exception.WorkerEmailRequiredException;
import com.somoscuidadores.pv.workers.domain.exception.WorkerHasNoAccessException;
import com.somoscuidadores.pv.workers.domain.exception.WorkerNotFoundException;
import com.somoscuidadores.pv.workers.domain.exception.WorkerProfileNotLinkedException;
import com.somoscuidadores.pv.workers.domain.exception.WorkerTaxIdAlreadyExistsException;
import com.somoscuidadores.pv.workers.domain.model.Absence;
import com.somoscuidadores.pv.workers.domain.model.AvailabilitySlot;
import com.somoscuidadores.pv.workers.domain.model.Qualification;
import com.somoscuidadores.pv.workers.domain.model.Worker;
import com.somoscuidadores.pv.workers.domain.model.WorkerData;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkerService implements ManageWorkersUseCase, ManageAbsencesUseCase, WorkerSelfServiceUseCase {

    private static final String WORKER = "TRABAJADOR";
    private static final String ABSENCE = "AUSENCIA";
    /** Historial de ausencias mostrado en la ficha. */
    private static final int ABSENCE_HISTORY_DAYS = 90;

    private final WorkerRepository workers;
    private final ManageUsersUseCase users;
    private final RecordAuditEventUseCase audit;
    private final SendNotificationsUseCase notifications;
    private final EmailStatusQuery emailStatus;
    private final Clock clock;

    public WorkerService(WorkerRepository workers, ManageUsersUseCase users, RecordAuditEventUseCase audit,
                         SendNotificationsUseCase notifications, EmailStatusQuery emailStatus, Clock clock) {
        this.workers = workers;
        this.users = users;
        this.audit = audit;
        this.notifications = notifications;
        this.emailStatus = emailStatus;
        this.clock = clock;
    }

    // ================================================================== ficha

    @Override
    @Transactional(readOnly = true)
    public PageResult<WorkerSummary> search(String text, RecordStatus status, PageQuery page) {
        return workers.search(text == null || text.isBlank() ? null : text.strip(), status, page, today());
    }

    @Override
    @Transactional(readOnly = true)
    public WorkerDetail get(UUID workerId) {
        return detail(load(workerId));
    }

    @Override
    @Transactional
    public WorkerDetail create(WorkerData data, Actor actor) {
        ensureTaxIdFree(data.taxId(), null);
        Worker worker = Worker.create(data, clock.instant());
        workers.insert(worker);
        record(actor, "TRABAJADOR_CREADO", WORKER, worker.id(), Changes.diff(Map.of(), data.auditFields(), Set.of()));
        return detail(worker);
    }

    @Override
    @Transactional
    public WorkerDetail update(UUID workerId, long expectedVersion, WorkerData data, Actor actor) {
        Worker current = load(workerId);
        ensureTaxIdFree(data.taxId(), workerId);
        if (current.hasAccess() && data.email() == null) {
            throw new WorkerEmailRequiredException(); // con acceso, el correo es su usuario para entrar
        }
        Map<String, Object> changes = Changes.diff(current.data().auditFields(), data.auditFields(), Set.of());
        if (!changes.isEmpty()) {
            workers.update(current.withData(data), expectedVersion);
            record(actor, "TRABAJADOR_MODIFICADO", WORKER, workerId, changes);
            if (current.hasAccess()) {
                syncAccount(current.userId(), data, actor);
            }
        }
        return get(workerId);
    }

    @Override
    @Transactional
    public WorkerDetail changeStatus(UUID workerId, RecordStatus status, Actor actor) {
        Worker current = lock(workerId);
        if (current.status() == status) {
            return detail(current);
        }
        workers.update(current.withStatus(status), current.version());
        if (current.hasAccess()) {
            UserStatus userStatus = status == RecordStatus.ACTIVO ? UserStatus.ACTIVO : UserStatus.DESACTIVADO;
            users.update(current.userId(), new UpdateUserCommand(null, null, userStatus, null), actor);
        }
        record(actor, status == RecordStatus.ACTIVO ? "TRABAJADOR_REACTIVADO" : "TRABAJADOR_DADO_DE_BAJA", WORKER,
            workerId, Changes.fields("accesoApp", current.hasAccess() ? "sincronizado" : "sin acceso"));
        return get(workerId);
    }

    @Override
    @Transactional
    public WorkerDetail grantAccess(UUID workerId, String initialPassword, Actor actor) {
        Worker worker = lock(workerId);
        if (worker.hasAccess()) {
            throw new WorkerAlreadyHasAccessException();
        }
        if (worker.status() != RecordStatus.ACTIVO) {
            throw new InactiveWorkerException();
        }
        if (worker.data().email() == null) {
            throw new WorkerEmailRequiredException();
        }
        UserView user = users.create(
            new CreateUserCommand(worker.data().email(), worker.data().fullName(), Role.TRABAJADOR, initialPassword),
            actor);
        workers.update(worker.withUser(user.id()), worker.version());
        record(actor, "TRABAJADOR_ACCESO_CONCEDIDO", WORKER, workerId,
            Changes.fields("usuario", user.id().toString(), "email", user.email()));
        // Misma transacción: si algo falla, no queda ni el acceso ni el aviso.
        // La contraseña inicial va solo en el correo (no en el aviso de la app) y al entrar hay que cambiarla.
        notifications.send(List.of(user.id()),
            welcome(user.email(), "BIENVENIDA:" + user.id()).withEmailOnlyNote(passwordNote(initialPassword)));
        return get(workerId);
    }

    @Override
    @Transactional
    public WelcomeResult sendWelcome(UUID workerId, Actor actor) {
        Worker worker = load(workerId);
        if (!worker.hasAccess()) {
            throw new WorkerHasNoAccessException();
        }
        if (worker.status() != RecordStatus.ACTIVO) {
            throw new InactiveWorkerException();
        }
        if (!notifications.emailAvailable()) {
            throw new EmailNotConfiguredException();
        }
        String email = worker.data().email();
        // Repara fichas cuyo correo se cambió antes de que se sincronizara con su usuario de la app
        syncAccount(worker.userId(), worker.data(), actor);
        // Reenviar la bienvenida pone una contraseña provisional nueva (la anterior no se puede recuperar: solo se
        // guarda su hash) y la manda por correo; al entrar, la app pide cambiarla. Cierra las sesiones abiertas.
        String provisional = ProvisionalPassword.generate();
        users.update(worker.userId(), new UpdateUserCommand(null, null, null, provisional), actor);
        // Clave con la hora: cada envío pedido por la oficina es un aviso nuevo (no se descarta como repetido)
        notifications.send(List.of(worker.userId()),
            welcome(email, "BIENVENIDA:" + worker.userId() + ":" + clock.instant().toEpochMilli())
                .withEmailOnlyNote(passwordNote(provisional)));
        record(actor, "TRABAJADOR_BIENVENIDA_ENVIADA", WORKER, workerId,
            Changes.fields("email", email, "contrasena", "provisional nueva"));
        // Se devuelve a la oficina para que pueda dictarla si el correo tarda o no llega
        return new WelcomeResult(get(workerId), provisional);
    }

    /** El usuario de la app sigue a la ficha: mismo correo (su usuario para entrar) y mismo nombre. */
    private void syncAccount(UUID userId, WorkerData data, Actor actor) {
        users.changeEmail(userId, data.email(), actor);
        users.update(userId, new UpdateUserCommand(data.fullName(), null, null, null), actor);
    }

    /**
     * Aviso de bienvenida: dirección de la app (el enlace lo añade el correo: lleva directo a elegir contraseña,
     * donde se escribe el correo, la provisional y la nueva sin entrar antes) y usuario. La contraseña NO va aquí
     * (este texto se guarda y se ve en la app): va aparte, solo en el correo, con {@link #passwordNote}.
     */
    private static Message welcome(String email, String dedupeKey) {
        return new Message(NotificationKind.BIENVENIDA, "Ya tienes acceso a Somos Cuidadores PV",
            "La oficina te ha dado acceso a la aplicación de Somos Cuidadores PV. Desde ella verás tu agenda, "
                + "ficharás tus servicios y recibirás los avisos.\n\n"
                + "Tu usuario es este correo: " + email,
            "/cambiar-contrasena", null, dedupeKey);
    }

    /** Solo para el correo: la contraseña provisional y la obligación de cambiarla al entrar. */
    private static String passwordNote(String password) {
        return "Tu contraseña provisional es: " + password + "\n"
            + "Al entrar por primera vez, la aplicación te pedirá que elijas una contraseña nueva. "
            + "No compartas este correo con nadie.";
    }

    // ================================================================== habilitaciones y disponibilidad

    @Override
    @Transactional
    public WorkerDetail addQualification(UUID workerId, QualificationInput in, Actor actor) {
        load(workerId);
        Qualification q = Qualification.create(workerId, in.type(), in.description(), in.issuedOn(), in.expiresOn(),
            today(), clock.instant());
        workers.insertQualification(q);
        record(actor, "HABILITACION_ANADIDA", WORKER, workerId, Changes.fields("tipo", q.type().name(),
            "descripcion", q.description(), "caduca", q.expiresOn()));
        return get(workerId);
    }

    @Override
    @Transactional
    public WorkerDetail removeQualification(UUID workerId, UUID qualificationId, Actor actor) {
        load(workerId);
        Qualification q = workers.qualificationsOf(workerId).stream()
            .filter(x -> x.id().equals(qualificationId)).findFirst()
            .orElseThrow(QualificationNotFoundException::new);
        workers.deleteQualification(workerId, qualificationId);
        record(actor, "HABILITACION_ELIMINADA", WORKER, workerId, Changes.fields("tipo", q.type().name(),
            "descripcion", q.description()));
        return get(workerId);
    }

    @Override
    @Transactional
    public WorkerDetail replaceAvailability(UUID workerId, List<AvailabilitySlot> slots, Actor actor) {
        lock(workerId);
        List<AvailabilitySlot> week = AvailabilitySlot.validateWeek(slots);
        workers.replaceAvailability(workerId, week);
        record(actor, "DISPONIBILIDAD_MODIFICADA", WORKER, workerId,
            Changes.fields("franjas", week.stream().map(s -> s.dayOfWeek() + " " + s.start() + "-" + s.end()).toList()));
        return get(workerId);
    }

    // ================================================================== ausencias (oficina)

    @Override
    @Transactional(readOnly = true)
    public List<AbsenceView> pending() {
        return workers.pendingAbsences().stream()
            .map(a -> new AbsenceView(a, load(a.workerId()).data().fullName()))
            .toList();
    }

    @Override
    @Transactional
    public WorkerDetail register(UUID workerId, AbsenceInput in, Actor actor) {
        Worker worker = lock(workerId);
        Absence absence = Absence.register(workerId, in.type(), in.startDate(), in.endDate(), in.reason(),
            actor.userId(), clock.instant());
        insertAbsence(worker, absence, actor, "AUSENCIA_REGISTRADA");
        return get(workerId);
    }

    @Override
    @Transactional
    public AbsenceView approve(UUID absenceId, Actor actor) {
        return decide(absenceId, actor, "AUSENCIA_APROBADA", a -> a.approve(actor.userId(), clock.instant()));
    }

    @Override
    @Transactional
    public AbsenceView reject(UUID absenceId, Actor actor) {
        return decide(absenceId, actor, "AUSENCIA_RECHAZADA", a -> a.reject(actor.userId(), clock.instant()));
    }

    @Override
    @Transactional
    public AbsenceView cancel(UUID absenceId, Actor actor) {
        return decide(absenceId, actor, "AUSENCIA_CANCELADA", a -> a.cancel(actor.userId(), clock.instant()));
    }

    private AbsenceView decide(UUID absenceId, Actor actor, String action,
                               java.util.function.UnaryOperator<Absence> transition) {
        Absence current = workers.lockAbsence(absenceId).orElseThrow(AbsenceNotFoundException::new);
        Absence next = transition.apply(current);
        workers.updateAbsence(next, current.version());
        record(actor, action, ABSENCE, absenceId, absenceFields(next));
        return new AbsenceView(next, load(next.workerId()).data().fullName());
    }

    // ================================================================== autoservicio del trabajador

    @Override
    @Transactional(readOnly = true)
    public WorkerDetail myProfile(Actor actor) {
        return detail(mine(actor));
    }

    @Override
    @Transactional
    public WorkerDetail requestAbsence(AbsenceInput in, Actor actor) {
        Worker me = lock(mine(actor).id());
        if (me.status() != RecordStatus.ACTIVO) {
            throw new InactiveWorkerException();
        }
        Absence absence = Absence.request(me.id(), in.type(), in.startDate(), in.endDate(), in.reason(),
            actor.userId(), today(), clock.instant());
        insertAbsence(me, absence, actor, "AUSENCIA_SOLICITADA");
        return get(me.id());
    }

    @Override
    @Transactional
    public WorkerDetail cancelMyAbsence(UUID absenceId, Actor actor) {
        Worker me = mine(actor);
        Absence current = workers.lockAbsence(absenceId)
            .filter(a -> a.workerId().equals(me.id())) // nunca la de otro trabajador: 404 indistinguible
            .orElseThrow(AbsenceNotFoundException::new);
        Absence next = current.cancelByWorker(actor.userId(), today(), clock.instant());
        workers.updateAbsence(next, current.version());
        record(actor, "AUSENCIA_RETIRADA", ABSENCE, absenceId, absenceFields(next));
        return get(me.id());
    }

    // ================================================================== auxiliares

    private void insertAbsence(Worker worker, Absence absence, Actor actor, String action) {
        if (workers.overlapsActiveAbsence(worker.id(), absence.startDate(), absence.endDate(), null)) {
            throw new AbsenceOverlapException();
        }
        workers.insertAbsence(absence);
        record(actor, action, ABSENCE, absence.id(), absenceFields(absence));
    }

    private static Map<String, Object> absenceFields(Absence a) {
        return Changes.fields("trabajador", a.workerId().toString(), "tipo", a.type().name(),
            "desde", a.startDate().toString(), "hasta", a.endDate().toString(), "estado", a.status().name());
    }

    private Worker mine(Actor actor) {
        return workers.findByUserId(actor.userId()).orElseThrow(WorkerProfileNotLinkedException::new);
    }

    private Worker load(UUID id) {
        return workers.findById(id).orElseThrow(WorkerNotFoundException::new);
    }

    private Worker lock(UUID id) {
        return workers.lockById(id).orElseThrow(WorkerNotFoundException::new);
    }

    private WorkerDetail detail(Worker w) {
        LocalDate today = today();
        WelcomeEmail welcome = w.hasAccess()
            ? emailStatus.latestEmail(w.userId(), NotificationKind.BIENVENIDA)
                .map(e -> new WelcomeEmail(e.status(), e.requestedAt(), e.sentAt(), e.lastError())).orElse(null)
            : null;
        return new WorkerDetail(w, workers.qualificationsOf(w.id()), workers.availabilityOf(w.id()),
            workers.absencesOf(w.id(), today.minusDays(ABSENCE_HISTORY_DAYS)), today, welcome,
            notifications.emailAvailable());
    }

    private void ensureTaxIdFree(String taxId, UUID excludeId) {
        if (workers.taxIdUsedByAnother(taxId, excludeId)) {
            throw new WorkerTaxIdAlreadyExistsException();
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private void record(Actor actor, String action, String entity, UUID id, Map<String, Object> changes) {
        audit.record(new AuditEvent(actor.userId(), actor.email(), action, entity, id.toString(), changes,
            actor.ipAddress()));
    }
}
