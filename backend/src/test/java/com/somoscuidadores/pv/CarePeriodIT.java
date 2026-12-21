package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.scheduling.application.port.input.ManageCarePeriodsUseCase;
import com.somoscuidadores.pv.scheduling.application.port.input.ServiceRemindersUseCase;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import com.somoscuidadores.pv.support.MovableClock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Asistencia hospitalaria por periodos: un servicio por día asignado al trabajador, aviso a la oficina la víspera
 * del fin previsto, prórroga con historial, cambio de fecha, retirar o cambiar al trabajador, mantener y finalizar.
 * Nada se finaliza ni se retira solo.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + CarePeriodIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(CarePeriodIT.TestBeans.class)
class CarePeriodIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final String BASE = "/api/v1/care-periods";

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        MovableClock movableClock() {
            return new MovableClock(BusinessTime.ZONE);
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper json;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    MovableClock clock;

    @Autowired
    ManageCarePeriodsUseCase periods;

    @Autowired
    ServiceRemindersUseCase reminders;

    ApiClient api;
    String admin;
    String recipientId;
    LocalDate day;

    @BeforeEach
    void setUp() {
        clock.set(null);
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        String clientId = api.post("/api/v1/clients", Map.of("fullName", "Familia Hospital"), admin).text("id");
        recipientId = api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName", "Paciente Ingresado",
            "address", "Calle Sol 7", "postalCode", "48001", "city", "Bilbao"), admin)
            .node().get("recipients").get(0).get("id").asString();
        // Cada prueba en días distintos y lejanos para no chocar con las demás
        day = LocalDate.now(BusinessTime.ZONE).plusDays(20 + (int) (Math.random() * 300));
    }

    @Test
    void aPeriodGeneratesOneAssignedServicePerDayAndTheOfficeDecidesHowItEnds() {
        Worker maria = worker("María");
        Worker beto = worker("Beto");

        // Alta: tres días con turno de 08:00 a 20:00, asignados a María
        Res created = api.post(BASE, period(maria.id, day, day.plusDays(2)), admin);
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        JsonNode p = created.node();
        String id = p.get("period").get("id").asString();
        assertThat(p.get("typeName").asString()).isEqualTo("Asistencia hospitalaria");
        assertThat(p.get("period").get("workerName").asString()).isEqualTo(maria.name);
        assertThat(p.get("days")).hasSize(3);
        for (JsonNode d : p.get("days")) {
            assertThat(d.get("status").asString()).isEqualTo("ASIGNADO");
            assertThat(d.get("workerName").asString()).isEqualTo(maria.name);
        }
        assertThat(kinds(p)).containsExactly("ALTA");
        // Un único aviso a María por todo el periodo (no uno por día), y los tres días en su agenda
        assertThat(count("select count(*) from notification where recipient_user_id = ?::uuid and kind = "
            + "'SERVICIO_CONFIRMADO'", maria.userId)).isEqualTo(1);
        assertThat(api.get("/api/v1/workers/me/services?from=" + day + "&to=" + day.plusDays(2), maria.token)
            .node()).hasSize(3);

        // Recordatorio «mañana tienes un servicio» solo el primer día (luego ya conoce el periodo)
        clock.set(at(day.minusDays(1), "18:00"));
        reminders.sendDueReminders();
        clock.set(at(day, "18:00"));
        reminders.sendDueReminders();
        assertThat(count("select count(*) from notification where recipient_user_id = ?::uuid and kind = "
            + "'SERVICIO_RECORDATORIO'", maria.userId)).isEqualTo(1);

        // La víspera del fin previsto, desde las 09:00, la oficina recibe el aviso (una sola vez)
        clock.set(at(day.plusDays(1), "08:59"));
        periods.sendEndReminders();
        assertThat(visibleEndReminders(id)).isEmpty();
        clock.set(at(day.plusDays(1), "09:00"));
        periods.sendEndReminders();
        periods.sendEndReminders();
        List<String> sent = visibleEndReminders(id);
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0)).startsWith("Recordatorio: mañana finaliza el periodo previsto de asistencia "
            + "hospitalaria del trabajador " + maria.name + ". Verificar si el paciente continúa hospitalizado o si "
            + "recibió el alta. Gestionar la finalización o continuidad de la asignación.")
            .contains("Paciente: Paciente Ingresado").contains("Lugar: Hospital de Cruces, planta 4");
        assertThat(api.get(BASE + "/" + id, admin).node().get("period").get("endsTomorrow").asBoolean()).isTrue();

        // Prórroga dos días: se añaden los días (asignados a María), queda en el historial y el aviso se retira
        p = api.get(BASE + "/" + id, admin).node();
        Res stale = api.post(BASE + "/" + id + "/end-date", Map.of("date", day.plusDays(4).toString(),
            "version", p.get("version").asLong() + 7), admin);
        assertThat(stale.status()).isEqualTo(409);
        Res extended = api.post(BASE + "/" + id + "/end-date", Map.of("date", day.plusDays(4).toString(),
            "note", "Sigue ingresada", "version", p.get("version").asLong()), admin);
        assertThat(extended.status()).as(extended.body()).isEqualTo(200);
        p = extended.node();
        assertThat(p.get("days")).hasSize(5);
        assertThat(p.get("period").get("expectedEndDate").asString()).isEqualTo(day.plusDays(4).toString());
        assertThat(p.get("period").get("extensions").asInt()).isEqualTo(1);
        JsonNode ext = last(p);
        assertThat(ext.get("kind").asString()).isEqualTo("PRORROGA");
        assertThat(ext.get("previousEnd").asString()).isEqualTo(day.plusDays(2).toString());
        assertThat(ext.get("newEnd").asString()).isEqualTo(day.plusDays(4).toString());
        assertThat(ext.get("note").asString()).isEqualTo("Sigue ingresada");
        assertThat(visibleEndReminders(id)).isEmpty();
        assertThat(count("select count(*) from notification where recipient_user_id = ?::uuid and kind = "
            + "'SERVICIO_MODIFICADO' and title = 'Asistencia hospitalaria prorrogada'", maria.userId)).isEqualTo(1);

        // Nuevo aviso la víspera del nuevo fin; «mantener activo» lo anota y lo retira (sin volver a salir)
        clock.set(at(day.plusDays(3), "09:30"));
        periods.sendEndReminders();
        assertThat(visibleEndReminders(id)).hasSize(1);
        p = api.post(BASE + "/" + id + "/keep", Map.of("note", "Pendiente del alta médica",
            "version", p.get("version").asLong()), admin).node();
        assertThat(last(p).get("kind").asString()).isEqualTo("MANTENER");
        periods.sendEndReminders();
        assertThat(visibleEndReminders(id)).isEmpty();
        assertThat(p.get("period").get("status").asString()).isEqualTo("ACTIVO");

        // Adelantar el fin: el último día se cancela
        clock.set(at(day.minusDays(1), "10:00"));
        p = api.post(BASE + "/" + id + "/end-date", Map.of("date", day.plusDays(3).toString(),
            "version", p.get("version").asLong()), admin).node();
        assertThat(p.get("days")).hasSize(4);
        assertThat(last(p).get("kind").asString()).isEqualTo("CAMBIO_FIN");

        // Retirar a María: los días quedan pendientes de asignar y se le avisa
        p = api.post(BASE + "/" + id + "/remove-worker", Map.of("note", "Baja de María",
            "version", p.get("version").asLong()), admin).node();
        assertThat(p.get("period").has("workerName") && !p.get("period").get("workerName").isNull()).isFalse();
        for (JsonNode d : p.get("days")) {
            assertThat(d.get("status").asString()).isEqualTo("PENDIENTE");
        }
        assertThat(count("select count(*) from notification where recipient_user_id = ?::uuid and kind = "
            + "'SERVICIO_CANCELADO'", maria.userId)).isEqualTo(1);
        // Asignar a Beto: todos los días son suyos
        p = api.post(BASE + "/" + id + "/worker", Map.of("workerId", beto.id, "version", p.get("version").asLong()),
            admin).node();
        assertThat(p.get("period").get("workerName").asString()).isEqualTo(beto.name);
        for (JsonNode d : p.get("days")) {
            assertThat(d.get("workerName").asString()).isEqualTo(beto.name);
        }
        assertThat(count("select count(*) from service s join service_assignment a on a.service_id = s.id "
            + "where s.care_period_id = ?::uuid and a.status = 'ACTIVA'", id)).isEqualTo(4);

        // Beto empieza el primer día: ya no se puede finalizar antes de ese día
        clock.set(at(day, "07:30"));
        String firstDay = p.get("days").get(0).get("serviceId").asString();
        Res in = api.post("/api/v1/workers/me/services/" + firstDay + "/check-in", Map.of(), beto.token);
        assertThat(in.status()).as(in.body()).isEqualTo(200);
        Res tooEarly = api.post(BASE + "/" + id + "/finish", Map.of("date", day.minusDays(1).toString(),
            "version", p.get("version").asLong()), admin);
        assertThat(tooEarly.status()).isEqualTo(422);

        // Alta médica: último día el segundo; los días siguientes se cancelan y el periodo queda finalizado
        Res finished = api.post(BASE + "/" + id + "/finish", Map.of("date", day.plusDays(1).toString(),
            "note", "Alta médica", "version", p.get("version").asLong()), admin);
        assertThat(finished.status()).as(finished.body()).isEqualTo(200);
        p = finished.node();
        assertThat(p.get("period").get("status").asString()).isEqualTo("FINALIZADO");
        assertThat(p.get("period").get("actualEndDate").asString()).isEqualTo(day.plusDays(1).toString());
        assertThat(p.get("days")).hasSize(2);
        assertThat(kinds(p)).containsExactly("ALTA", "PRORROGA", "MANTENER", "CAMBIO_FIN", "TRABAJADOR_RETIRADO",
            "TRABAJADOR_ASIGNADO", "FINALIZADO");
        assertThat(api.post(BASE + "/" + id + "/end-date", Map.of("date", day.plusDays(6).toString(),
            "version", p.get("version").asLong()), admin).status()).isEqualTo(422);
        // Los días son servicios normales: el día empezado sigue con sus horas
        assertThat(count("select count(*) from service_execution where service_id = ?::uuid", firstDay)).isEqualTo(1);
    }

    @Test
    void nothingEndsOnItsOwnAndInvalidPeriodsAreRejected() {
        // Sin trabajador: los días quedan pendientes de asignar
        Res created = api.post(BASE, period(null, day, day), admin);
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String id = created.node().get("period").get("id").asString();
        assertThat(created.node().get("days").get(0).get("status").asString()).isEqualTo("PENDIENTE");

        clock.set(at(day.minusDays(1), "12:00"));
        periods.sendEndReminders();
        assertThat(visibleEndReminders(id).get(0)).contains("del trabajador (sin trabajador asignado)");

        // Pasado el fin previsto sigue activo hasta que la oficina decida
        clock.set(at(day.plusDays(3), "12:00"));
        periods.sendEndReminders();
        JsonNode p = api.get(BASE + "/" + id, admin).node().get("period");
        assertThat(p.get("status").asString()).isEqualTo("ACTIVO");
        assertThat(p.get("pastExpectedEnd").asBoolean()).isTrue();
        assertThat(api.get(BASE + "?status=ACTIVO", admin).body()).contains(id);

        clock.set(null);
        assertThat(api.post(BASE, period(null, day.plusDays(3), day.plusDays(1)), admin).status()).isEqualTo(400);
        assertThat(api.post(BASE, period(null, LocalDate.now(BusinessTime.ZONE).minusDays(2), day), admin).status())
            .isEqualTo(400);
        Map<String, Object> sameHours = period(null, day, day.plusDays(1));
        sameHours.put("shiftEnd", "08:00");
        assertThat(api.post(BASE, sameHours, admin).status()).isEqualTo(400);
        // Turno de noche (22:00–08:00): cada día termina a la mañana siguiente
        Map<String, Object> night = period(null, day.plusDays(5), day.plusDays(6));
        night.put("shiftStart", "22:00");
        night.put("shiftEnd", "08:00");
        Res n = api.post(BASE, night, admin);
        assertThat(n.status()).as(n.body()).isEqualTo(201);
        assertThat(n.node().get("days")).hasSize(2);
        // Un trabajador no puede tener dos periodos a la vez
        Worker eva = worker("Eva");
        assertThat(api.post(BASE, period(eva.id, day.plusDays(10), day.plusDays(11)), admin).status()).isEqualTo(201);
        Res clash = api.post(BASE, period(eva.id, day.plusDays(11), day.plusDays(12)), admin);
        assertThat(clash.status()).isEqualTo(409);
        assertThat(clash.body()).contains("no puede hacer este servicio");
        // Solo la oficina
        assertThat(api.get(BASE, eva.token).status()).isEqualTo(403);
    }

    // ------------------------------------------------------------------ auxiliares

    private Map<String, Object> period(String workerId, LocalDate from, LocalDate to) {
        Map<String, Object> m = new HashMap<>(Map.of("careRecipientId", recipientId, "startDate", from.toString(),
            "expectedEndDate", to.toString(), "shiftStart", "08:00", "shiftEnd", "20:00",
            "place", "Hospital de Cruces, planta 4", "notes", "Habitación 412"));
        if (workerId != null) {
            m.put("workerId", workerId);
        }
        return m;
    }

    private List<String> visibleEndReminders(String periodId) {
        return jdbc.queryForList("select n.body from notification n join app_user u on u.id = n.recipient_user_id "
            + "where u.email = 'jefa@pv.test' and n.kind = 'PERIODO_FIN_PREVISTO' and n.link = ? "
            + "and n.deleted_at is null", String.class, "/panel/hospitalaria/" + periodId);
    }

    private static List<String> kinds(JsonNode detail) {
        List<String> out = new ArrayList<>();
        detail.get("events").forEach(e -> out.add(e.get("kind").asString()));
        return out;
    }

    private static JsonNode last(JsonNode detail) {
        JsonNode events = detail.get("events");
        return events.get(events.size() - 1);
    }

    private int count(String sql, Object... args) {
        return jdbc.queryForObject(sql, Integer.class, args);
    }

    private static Instant at(LocalDate d, String time) {
        return d.atTime(LocalTime.parse(time)).atZone(BusinessTime.ZONE).toInstant();
    }

    record Worker(String id, String name, String token, String userId) {
    }

    private Worker worker(String name) {
        String email = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String fullName = name + " " + email.substring(2, 6);
        String id = api.post("/api/v1/workers", Map.of("fullName", fullName, "taxId", dni(), "email", email), admin)
            .text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        String userId = jdbc.queryForObject("select id::text from app_user where email = ?", String.class, email);
        return new Worker(id, fullName, api.login(email, PWD), userId);
    }

    private static String dni() {
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        return n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
    }
}
