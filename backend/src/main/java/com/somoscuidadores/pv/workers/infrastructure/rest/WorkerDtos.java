package com.somoscuidadores.pv.workers.infrastructure.rest;

import com.somoscuidadores.pv.shared.domain.model.RecordStatus;
import com.somoscuidadores.pv.workers.application.port.input.ManageAbsencesUseCase.AbsenceView;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.AbsenceInput;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.QualificationInput;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.WelcomeEmail;
import com.somoscuidadores.pv.workers.application.port.input.ManageWorkersUseCase.WorkerDetail;
import com.somoscuidadores.pv.workers.domain.model.Absence;
import com.somoscuidadores.pv.workers.domain.model.AbsenceStatus;
import com.somoscuidadores.pv.workers.domain.model.AbsenceType;
import com.somoscuidadores.pv.workers.domain.model.AvailabilitySlot;
import com.somoscuidadores.pv.workers.domain.model.Qualification;
import com.somoscuidadores.pv.workers.domain.model.QualificationType;
import com.somoscuidadores.pv.workers.domain.model.WorkerData;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Contratos JSON del módulo de trabajadores. */
final class WorkerDtos {

    private WorkerDtos() {
    }

    record WorkerRequest(String fullName, String taxId, String email, String phone, String address, String city,
                         String notes, Long version) {

        WorkerData toData() {
            return WorkerData.of(fullName, taxId, email, phone, address, city, notes);
        }
    }

    record QualificationRequest(QualificationType type, String description, LocalDate issuedOn, LocalDate expiresOn) {

        QualificationInput toInput() {
            return new QualificationInput(type, description, issuedOn, expiresOn);
        }
    }

    /** {@code dayOfWeek}: 1 = lunes … 7 = domingo (ISO-8601). Horas "HH:mm" en Europe/Madrid. */
    record SlotDto(int dayOfWeek, LocalTime start, LocalTime end) {

        AvailabilitySlot toSlot() {
            if (dayOfWeek < 1 || dayOfWeek > 7) {
                throw new com.somoscuidadores.pv.shared.domain.exception.InvalidInputException(
                    "disponibilidad-invalida", "El día de la semana debe estar entre 1 (lunes) y 7 (domingo).");
            }
            return new AvailabilitySlot(DayOfWeek.of(dayOfWeek), start, end);
        }

        static SlotDto from(AvailabilitySlot s) {
            return new SlotDto(s.dayOfWeek().getValue(), s.start(), s.end());
        }
    }

    record AbsenceRequest(AbsenceType type, LocalDate startDate, LocalDate endDate, String reason) {

        AbsenceInput toInput() {
            return new AbsenceInput(type, startDate, endDate, reason);
        }
    }

    record AccessRequest(String password) {

        @Override
        public String toString() {
            return "AccessRequest[***]";
        }
    }

    record QualificationResponse(UUID id, QualificationType type, String description, LocalDate issuedOn,
                                 LocalDate expiresOn, boolean expired, boolean expiresSoon) {

        static QualificationResponse from(Qualification q, LocalDate today) {
            return new QualificationResponse(q.id(), q.type(), q.description(), q.issuedOn(), q.expiresOn(),
                q.isExpired(today), q.expiresSoon(today));
        }
    }

    record AbsenceResponse(UUID id, UUID workerId, String workerName, AbsenceType type, LocalDate startDate,
                           LocalDate endDate, long days, AbsenceStatus status, String reason, Instant createdAt,
                           Instant decidedAt) {

        static AbsenceResponse from(Absence a, String workerName) {
            return new AbsenceResponse(a.id(), a.workerId(), workerName, a.type(), a.startDate(), a.endDate(),
                a.days(), a.status(), a.reason(), a.createdAt(), a.decidedAt());
        }

        static AbsenceResponse from(AbsenceView v) {
            return from(v.absence(), v.workerName());
        }
    }

    record WorkerResponse(UUID id, String fullName, String taxId, String email, String phone, String address,
                          String city, String notes, RecordStatus status, boolean hasAccess, Instant createdAt,
                          long version, List<QualificationResponse> qualifications, List<SlotDto> availability,
                          List<AbsenceResponse> absences, WelcomeEmailResponse welcomeEmail, Boolean emailConfigured) {

        static WorkerResponse from(WorkerDetail d) {
            return build(d, true);
        }

        /** Vista para el propio trabajador: sin las notas internas de la oficina. */
        static WorkerResponse forSelf(WorkerDetail d) {
            return build(d, false);
        }

        private static WorkerResponse build(WorkerDetail d, boolean includeNotes) {
            var w = d.worker();
            var data = w.data();
            return new WorkerResponse(w.id(), data.fullName(), data.taxId(), data.email(), data.phone(),
                data.address(), data.city(), includeNotes ? data.notes() : null, w.status(), w.hasAccess(),
                w.createdAt(), w.version(),
                d.qualifications().stream().map(q -> QualificationResponse.from(q, d.today())).toList(),
                d.availability().stream().map(SlotDto::from).toList(),
                d.absences().stream().map(a -> AbsenceResponse.from(a, data.fullName())).toList(),
                includeNotes && d.welcomeEmail() != null ? WelcomeEmailResponse.from(d.welcomeEmail()) : null,
                includeNotes ? d.emailConfigured() : null);
        }
    }

    /** Estado del último correo de bienvenida (solo para la oficina). */
    record WelcomeEmailResponse(String status, Instant requestedAt, Instant sentAt, String lastError) {
        static WelcomeEmailResponse from(WelcomeEmail e) {
            return new WelcomeEmailResponse(e.status(), e.requestedAt(), e.sentAt(), e.lastError());
        }
    }
}
