package com.somoscuidadores.pv.workers.application.port.input;

import com.somoscuidadores.pv.shared.domain.model.Actor;
import com.somoscuidadores.pv.shared.domain.model.PageResult;
import com.somoscuidadores.pv.shared.domain.model.PageResult.PageQuery;
import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.workers.domain.model.Absence;
import com.somoscuidadores.pv.workers.domain.model.AbsenceType;
import com.somoscuidadores.pv.workers.domain.model.AvailabilitySlot;
import com.somoscuidadores.pv.workers.domain.model.Qualification;
import com.somoscuidadores.pv.workers.domain.model.QualificationType;
import com.somoscuidadores.pv.workers.domain.model.Worker;
import com.somoscuidadores.pv.workers.domain.model.WorkerData;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Gestión de trabajadores por la oficina (permiso TRABAJADORES_GESTIONAR). */
public interface ManageWorkersUseCase {

    PageResult<WorkerSummary> search(String text, RecordStatus status, PageQuery page);

    WorkerDetail get(UUID workerId);

    WorkerDetail create(WorkerData data, Actor actor);

    WorkerDetail update(UUID workerId, long expectedVersion, WorkerData data, Actor actor);

    /** Dar de baja a un trabajador desactiva también su acceso a la aplicación. */
    WorkerDetail changeStatus(UUID workerId, RecordStatus status, Actor actor);

    /** Crea su usuario (rol TRABAJADOR, con su correo) y lo vincula a la ficha. Requiere USUARIOS_GESTIONAR. */
    WorkerDetail grantAccess(UUID workerId, String initialPassword, Actor actor);

    /**
     * Vuelve a enviar el aviso de bienvenida (correo y app) a un trabajador que ya tiene acceso, p. ej. si se le
     * dio antes de existir este aviso o no le llegó. No incluye la contraseña.
     */
    WelcomeResult sendWelcome(UUID workerId, Actor actor);

    WorkerDetail addQualification(UUID workerId, QualificationInput input, Actor actor);

    WorkerDetail removeQualification(UUID workerId, UUID qualificationId, Actor actor);

    WorkerDetail replaceAvailability(UUID workerId, List<AvailabilitySlot> slots, Actor actor);

    record WorkerSummary(UUID id, String fullName, String taxId, String email, String phone, RecordStatus status,
                         boolean hasAccess, int expiredQualifications, int pendingAbsences) {
    }

    /** Ficha completa. {@code absences}: las vigentes y las que terminaron en los últimos 90 días. */
    /**
     * @param welcomeEmail    último correo de bienvenida (nulo si nunca se pidió o no tiene acceso)
     * @param emailConfigured el servidor puede enviar correos
     */
    record WorkerDetail(Worker worker, List<Qualification> qualifications, List<AvailabilitySlot> availability,
                        List<Absence> absences, LocalDate today, WelcomeEmail welcomeEmail, boolean emailConfigured) {
    }

    /** Si el correo de bienvenida salió: PENDIENTE (en cola o reintentando), ENVIADO, FALLIDO o CANCELADO. */
    record WelcomeEmail(String status, java.time.Instant requestedAt, java.time.Instant sentAt, String lastError) {
    }

    /**
     * Resultado de reenviar la bienvenida. {@code provisionalPassword} se muestra UNA vez a la oficina para que pueda
     * dictarla si el correo no llega (la contraseña anterior ya no sirve); no se guarda en claro en ningún sitio.
     */
    record WelcomeResult(WorkerDetail worker, String provisionalPassword) {
        @Override
        public String toString() {
            return "WelcomeResult[worker=" + worker.worker().id() + ", provisionalPassword=***]";
        }
    }

    record QualificationInput(QualificationType type, String description, LocalDate issuedOn, LocalDate expiresOn) {
    }

    record AbsenceInput(AbsenceType type, LocalDate startDate, LocalDate endDate, String reason) {
    }
}
