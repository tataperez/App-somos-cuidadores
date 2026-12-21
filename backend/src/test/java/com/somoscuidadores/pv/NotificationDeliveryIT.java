package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;

import com.somoscuidadores.pv.notifications.application.port.input.DeliverNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.input.PurgeNotificationsUseCase;
import com.somoscuidadores.pv.notifications.application.port.output.EmailSender;
import com.somoscuidadores.pv.scheduling.application.port.input.ServiceRemindersUseCase;
import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import com.somoscuidadores.pv.support.MovableClock;
import com.somoscuidadores.pv.support.WebPushTestKeys;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.Signature;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterAll;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Fase 9: avisos por correo y push. El correo se captura con un emisor de prueba; el push va de verdad por HTTP a
 * un servicio push local que guarda lo recibido, y la prueba lo descifra con la clave del «navegador».
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + NotificationDeliveryIT.ADMIN_PASSWORD,
    "app.notifications.push.allowed-hosts=localhost",
    "app.public-url=https://app.pv.test"
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(NotificationDeliveryIT.TestBeans.class)
class NotificationDeliveryIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    static final String WELCOME_SUBJECT = "Ya tienes acceso a Somos Cuidadores PV";
    static final Base64.Encoder B64 = Base64.getUrlEncoder().withoutPadding();
    static final WebPushTestKeys VAPID = WebPushTestKeys.generate();
    static final PushService PUSH = PushService.start();

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void vapid(DynamicPropertyRegistry r) {
        r.add("app.notifications.push.public-key", () -> B64.encodeToString(VAPID.publicKey()));
        r.add("app.notifications.push.private-key", () -> B64.encodeToString(VAPID.privateScalar()));
        r.add("app.notifications.push.subject", () -> "mailto:avisos@pv.test");
    }

    @AfterAll
    static void stopPush() {
        PUSH.server.stop(0);
    }

    @TestConfiguration
    static class TestBeans {
        @Bean
        @Primary
        MovableClock movableClock() {
            return new MovableClock(BusinessTime.ZONE);
        }

        @Bean
        RecordingEmail recordingEmail() {
            return new RecordingEmail();
        }
    }

    /** Emisor de correo de prueba: guarda lo enviado y puede simular un proveedor caído. */
    static class RecordingEmail implements EmailSender {
        final List<String[]> sent = new CopyOnWriteArrayList<>();
        final AtomicBoolean down = new AtomicBoolean();

        @Override
        public void send(String to, String subject, String text) {
            if (down.get()) {
                throw new IllegalStateException("SMTP no disponible");
            }
            sent.add(new String[] {to, subject, text});
        }

        List<String[]> to(String email) {
            return sent.stream().filter(m -> m[0].equals(email)).toList();
        }
    }

    /** Servicio push local: guarda cabeceras y cuerpo, y responde con el código que se le indique. */
    record PushService(HttpServer server, List<Received> received, AtomicInteger status) {
        record Received(String path, Map<String, List<String>> headers, byte[] body) {
        }

        static PushService start() {
            try {
                HttpServer s = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
                List<Received> got = new CopyOnWriteArrayList<>();
                AtomicInteger status = new AtomicInteger(201);
                s.createContext("/push/", ex -> {
                    got.add(new Received(ex.getRequestURI().getPath(), Map.copyOf(ex.getRequestHeaders()),
                        ex.getRequestBody().readAllBytes()));
                    ex.sendResponseHeaders(status.get(), -1);
                    ex.close();
                });
                s.start();
                return new PushService(s, got, status);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
        }

        String endpoint(String id) {
            return "http://localhost:" + server.getAddress().getPort() + "/push/" + id;
        }

        List<Received> at(String id) {
            return received.stream().filter(r -> r.path().equals("/push/" + id)).toList();
        }
    }

    record Worker(String id, String name, String email, String token, String userId) {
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
    RecordingEmail email;

    @Autowired
    DeliverNotificationsUseCase deliveries;

    @Autowired
    ServiceRemindersUseCase reminders;

    @Autowired
    PurgeNotificationsUseCase retention;

    ApiClient api;
    String admin;
    String typeId;
    String recipientId;
    LocalDate day;

    @BeforeEach
    void setUp() {
        clock.set(null);
        email.down.set(false);
        PUSH.status().set(201);
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        typeId = api.get("/api/v1/service-types", admin).node().get(0).get("id").asString();
        String clientId = api.post("/api/v1/clients", Map.of("fullName", "Familia Avisos"), admin).text("id");
        recipientId = api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName", "Dolores Avisos",
            "address", "Calle Sol 7", "postalCode", "28004", "city", "Madrid"), admin)
            .node().get("recipients").get(0).get("id").asString();
        // Cada prueba en un día distinto y lejano para no chocar con las demás
        day = LocalDate.now(BusinessTime.ZONE).plusDays(10 + (int) (Math.random() * 300));
        deliveries.deliverDue(); // vacía lo que hayan dejado pruebas anteriores
    }

    @Test
    void encryptedPushReachesTheWorkerOnceAndWorkNoticesDoNotGoByEmail() throws Exception {
        Worker ana = worker("Ana");
        WebPushTestKeys browser = WebPushTestKeys.generate();
        String device = UUID.randomUUID().toString();

        JsonNode prefs = api.get("/api/v1/notifications/me/preferences", ana.token).node();
        assertThat(prefs.get("pushAvailable").asBoolean()).isTrue();
        assertThat(prefs.get("accountEmail").asString()).isEqualTo(ana.email);
        assertThat(api.get("/api/v1/notifications/push/public-key", ana.token).text("publicKey"))
            .isEqualTo(B64.encodeToString(VAPID.publicKey()));

        // Solo servicios push conocidos (aquí, localhost): nada de direcciones arbitrarias
        assertThat(subscribe(ana, "https://evil.example/push/x", browser).status()).isEqualTo(400);
        assertThat(subscribe(ana, "http://localhost:" + port + "/push/x", WebPushTestKeys.generate()).status())
            .isEqualTo(204);
        api.delete("/api/v1/notifications/me/push-subscriptions",
            Map.of("endpoint", "http://localhost:" + port + "/push/x"), ana.token);
        assertThat(subscribe(ana, PUSH.endpoint(device), browser).status()).isEqualTo(204);
        assertThat(api.get("/api/v1/notifications/me/preferences", ana.token).node().get("devices").asInt()).isEqualTo(1);

        String s = service("10:00", "12:00");
        api.post("/api/v1/services/" + s + "/publish", null, admin);
        // Solo push: la comunicación de los servicios es en la app, no por correo
        assertThat(deliveryStatuses(s, ana)).containsExactly("PENDIENTE");
        assertThat(status(s, ana, "SERVICIO_DISPONIBLE", "CORREO")).isNull();

        deliveries.deliverDue();
        assertThat(email.to(ana.email)).isEmpty();

        // Push: cifrado para el navegador, con VAPID válido para ese servicio push
        List<PushService.Received> pushes = PUSH.at(device);
        assertThat(pushes).hasSize(1);
        PushService.Received p = pushes.get(0);
        assertThat(p.headers().get("Content-encoding")).containsExactly("aes128gcm");
        assertThat(p.headers().get("Ttl")).containsExactly("86400");
        JsonNode payload = json.readTree(new String(browser.decrypt(p.body()), StandardCharsets.UTF_8));
        assertThat(payload.get("title").asString()).isEqualTo("Nuevo servicio disponible - Somos Cuidadores");
        assertThat(payload.get("link").asString()).isEqualTo("/trabajador");
        assertThat(payload.get("body").asString()).contains("Dolores Avisos");
        String auth = p.headers().get("Authorization").get(0);
        assertThat(auth).startsWith("vapid t=").endsWith(", k=" + B64.encodeToString(VAPID.publicKey()));
        String[] jwt = auth.substring(8, auth.indexOf(", k=")).split("\\.");
        assertThat(new String(Base64.getUrlDecoder().decode(jwt[1]), StandardCharsets.UTF_8))
            .contains("\"aud\":\"http://localhost:" + PUSH.server().getAddress().getPort() + "\"")
            .contains("\"sub\":\"mailto:avisos@pv.test\"");
        Signature es256 = Signature.getInstance("SHA256withECDSAinP1363Format");
        es256.initVerify(com.somoscuidadores.pv.notifications.infrastructure.push.WebPushCrypto.publicKey(VAPID.publicKey()));
        es256.update((jwt[0] + "." + jwt[1]).getBytes(StandardCharsets.US_ASCII));
        assertThat(es256.verify(Base64.getUrlDecoder().decode(jwt[2]))).isTrue();

        assertThat(deliveryStatuses(s, ana)).containsOnly("ENVIADO");

        // Sin duplicados: volver a procesar o volver a publicar no reenvía nada
        deliveries.deliverDue();
        api.post("/api/v1/services/" + s + "/publish", null, admin);
        deliveries.deliverDue();
        assertThat(PUSH.at(device)).hasSize(1);

        // Si el navegador ya no tiene la suscripción (410), se borra y no se insiste; el aviso sigue en la app
        PUSH.status().set(410);
        String s2 = service("15:00", "16:00");
        api.post("/api/v1/services/" + s2 + "/publish", null, admin);
        deliveries.deliverDue();
        assertThat(api.get("/api/v1/notifications/me/preferences", ana.token).node().get("devices").asInt()).isZero();
        assertThat(status(s2, ana, "SERVICIO_DISPONIBLE", "PUSH")).isEqualTo("CANCELADO");
        assertThat(api.get("/api/v1/notifications/me", ana.token).body()).contains(s2);
        assertThat(email.to(ana.email)).isEmpty();
    }

    @Test
    void aFailingProviderIsRetriedWithGrowingWaitsAndFinallyMarkedFailed() {
        // El único correo que queda es la bienvenida (el acceso a la app): se reintenta igual que antes
        email.down.set(true);
        Instant t0 = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS); // precisión de PostgreSQL
        clock.set(t0);
        String mail = newWorkerWithAccess("Beto");

        List<Duration> waits = List.of(Duration.ofMinutes(1), Duration.ofMinutes(5), Duration.ofMinutes(30),
            Duration.ofHours(2), Duration.ofHours(6));
        Instant now = t0;
        for (int attempt = 1; attempt <= 5; attempt++) {
            deliveries.deliverDue();
            Map<String, Object> d = welcomeDelivery(mail);
            assertThat(d.get("status")).isEqualTo("PENDIENTE");
            assertThat(d.get("attempts")).isEqualTo(attempt);
            assertThat(d.get("last_error").toString()).contains("SMTP no disponible");
            Instant next = ((java.sql.Timestamp) d.get("next_attempt_at")).toInstant();
            assertThat(next).isEqualTo(now.plus(waits.get(attempt - 1)));
            // Antes de tiempo no se reintenta
            clock.set(next.minusSeconds(1));
            deliveries.deliverDue();
            assertThat(welcomeDelivery(mail).get("attempts")).isEqualTo(attempt);
            now = next;
            clock.set(now);
        }
        deliveries.deliverDue(); // 6.º intento
        assertThat(welcomeDelivery(mail).get("status")).isEqualTo("FALLIDO");
        assertThat(email.to(mail)).isEmpty();

        // Si el proveedor vuelve antes de agotar los intentos, sale en el siguiente
        String mail2 = newWorkerWithAccess("Carla");
        deliveries.deliverDue();
        email.down.set(false);
        clock.set(clock.instant().plus(Duration.ofMinutes(1)));
        deliveries.deliverDue();
        assertThat(welcomeDelivery(mail2).get("status")).isEqualTo("ENVIADO");
        assertThat(email.to(mail2)).extracting(m -> m[1]).containsExactly(WELCOME_SUBJECT);
    }

    @Test
    void pendingSendsThatNoLongerMakeSenseAreCancelled() {
        Worker ana = worker("Ana");
        Worker beto = worker("Beto");
        subscribe(ana, PUSH.endpoint(UUID.randomUUID().toString()), WebPushTestKeys.generate());
        subscribe(beto, PUSH.endpoint(UUID.randomUUID().toString()), WebPushTestKeys.generate());
        String s = service("10:00", "12:00");
        api.post("/api/v1/services/" + s + "/publish", null, admin);

        // Ana acepta antes de que salgan los envíos: el «disponible» pendiente de Beto ya no sale
        Res r = api.post("/api/v1/workers/me/offers/" + offerId(ana, s) + "/accept", Map.of(), ana.token);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
        assertThat(status(s, beto, "SERVICIO_DISPONIBLE", "PUSH")).isEqualTo("CANCELADO");
        assertThat(status(s, beto, "SERVICIO_NO_DISPONIBLE", "PUSH")).isEqualTo("PENDIENTE");
        assertThat(status(s, ana, "SERVICIO_CONFIRMADO", "PUSH")).isEqualTo("PENDIENTE");
        // Nada por correo: ni a los trabajadores ni a la oficina
        assertThat(status(s, ana, "SERVICIO_CONFIRMADO", "CORREO")).isNull();
        deliveries.deliverDue();
        assertThat(email.to(ana.email)).isEmpty();
        assertThat(email.to(beto.email)).isEmpty();
        assertThat(email.to("jefa@pv.test")).noneMatch(m -> m[1].contains("ha aceptado un servicio"));
        assertThat(jdbc.queryForObject("select count(*) from notification n join app_user u on u.id = "
            + "n.recipient_user_id where u.email = 'jefa@pv.test' and n.kind = 'SERVICIO_ACEPTADO' and n.service_id = ?::uuid",
            Integer.class, s)).as("la oficina lo ve en la app").isEqualTo(1);

        // Cancelar el servicio: la confirmación que aún no ha salido se cancela y llega el aviso de cancelación
        String s2 = service("15:00", "16:00");
        assign(s2, ana.id);
        api.post("/api/v1/services/" + s2 + "/cancel", Map.of("reason", "La familia lo anula"), admin);
        assertThat(status(s2, ana, "SERVICIO_CONFIRMADO", "PUSH")).isEqualTo("CANCELADO");
        assertThat(status(s2, ana, "SERVICIO_CANCELADO", "PUSH")).isEqualTo("PENDIENTE");
    }

    @Test
    void preferencesAreSavedButWorkNoticesStayInTheApp() {
        Worker ana = worker("Ana");
        Res bad = api.put("/api/v1/notifications/me/preferences",
            Map.of("emailEnabled", true, "pushEnabled", true, "email", "no es un correo"), admin);
        assertThat(bad.status()).isEqualTo(400);
        JsonNode office = api.put("/api/v1/notifications/me/preferences",
            Map.of("emailEnabled", true, "pushEnabled", true, "email", "Direccion.Real@Ejemplo.es"), admin).node();
        assertThat(office.get("email").asString()).isEqualTo("direccion.real@ejemplo.es");

        String s = service("10:00", "12:00");
        api.post("/api/v1/services/" + s + "/publish", null, admin);
        api.post("/api/v1/workers/me/offers/" + offerId(ana, s) + "/accept", Map.of(), ana.token);
        deliveries.deliverDue();

        // Aunque el correo esté activado, los avisos de trabajo no llegan por correo: se ven en la app
        assertThat(email.to("direccion.real@ejemplo.es")).isEmpty();
        assertThat(email.to(ana.email)).isEmpty();
        assertThat(api.get("/api/v1/notifications/me/unread-count", ana.token).node().get("unread").asLong())
            .isGreaterThanOrEqualTo(2);
        assertThat(api.get("/api/v1/notifications/me", admin).body()).contains(ana.name + " ha aceptado un servicio");

        api.put("/api/v1/notifications/me/preferences", Map.of("emailEnabled", true, "pushEnabled", true, "email", ""), admin);
    }

    @Test
    void oldNotificationsAreDeletedAutomaticallyButPendingSendsAreKept() {
        String user = jdbc.queryForObject("select id::text from app_user where email = 'jefa@pv.test'", String.class);
        String tag = "retencion-" + UUID.randomUUID();
        // clave -> [días desde que se creó, días desde que se leyó (null = sin leer)]
        Map<String, Integer[]> rows = Map.of(
            "leido-hace-100", new Integer[] {120, 100},
            "leido-hace-10", new Integer[] {200, 10},
            "sin-leer-400", new Integer[] {400, null},
            "sin-leer-200", new Integer[] {200, null},
            "sin-leer-400-pendiente", new Integer[] {400, null});
        rows.forEach((key, d) -> jdbc.update("""
                insert into notification (id, recipient_user_id, kind, title, body, dedupe_key, created_at, read_at)
                values (gen_random_uuid(), ?::uuid, 'SERVICIO_ASIGNADO', 'Prueba', 'Prueba', ?,
                        now() - make_interval(days => ?::int), now() - make_interval(days => ?::int))
                """, user, tag + key, d[0], d[1]));
        // Un envío aún pendiente (vence más adelante): ese aviso no se borra aunque sea antiguo
        jdbc.update("""
                insert into notification_delivery (id, notification_id, channel, next_attempt_at)
                select gen_random_uuid(), id, 'CORREO', now() + interval '30 days' from notification where dedupe_key = ?
                """, tag + "sin-leer-400-pendiente");
        for (String status : List.of("ENVIADO", "PENDIENTE")) {
            jdbc.update("""
                    insert into contact_email (id, to_email, to_name, subject, body, dedupe_key, status,
                                               next_attempt_at, created_at)
                    values (gen_random_uuid(), 'familia@pv.test', 'Familia', 'Prueba', 'Prueba', ?, ?,
                            now() + interval '30 days', now() - interval '400 days')
                    """, tag + status, status);
        }

        PurgeNotificationsUseCase.Result r = retention.purge();

        assertThat(r.notifications()).isGreaterThanOrEqualTo(2);
        assertThat(jdbc.queryForList("select substring(dedupe_key from ?) from notification where dedupe_key like ? "
            + "order by 1", String.class, tag.length() + 1, tag + "%"))
            .containsExactly("leido-hace-10", "sin-leer-200", "sin-leer-400-pendiente");
        assertThat(jdbc.queryForList("select status from contact_email where dedupe_key like ?", String.class,
            tag + "%")).containsExactly("PENDIENTE");
        jdbc.update("delete from notification where dedupe_key like ?", tag + "%");
        jdbc.update("delete from contact_email where dedupe_key like ?", tag + "%");
    }

    @Test
    void eachPersonDeletesOnlyTheirOwnNotificationsAndTheyDoNotComeBack() {
        String me = "/api/v1/notifications/me";
        Worker ana = worker("Ana");
        Worker eva = worker("Eva");
        subscribe(ana, PUSH.endpoint(UUID.randomUUID().toString()), WebPushTestKeys.generate());
        int before = api.get(me, ana.token).node().size();
        String first = service("09:00", "10:00");
        assign(first, ana.id);
        assign(service("12:00", "13:00"), ana.id);
        JsonNode mine = api.get(me, ana.token).node();
        assertThat(mine.size()).isEqualTo(before + 2);
        long unread = api.get(me + "/unread-count", ana.token).node().get("unread").asLong();
        String id = null;
        for (JsonNode n : mine) {
            if (n.has("serviceId") && first.equals(n.get("serviceId").asString())) {
                id = n.get("id").asString();
            }
        }

        // Otra persona no puede borrarlo (404, sin revelar que existe) ni alguien sin sesión
        assertThat(api.delete(me + "/" + id, eva.token).status()).isEqualTo(404);
        assertThat(api.delete(me + "/" + id, (String) null).status()).isEqualTo(401);

        // Deja de verse y de contar, aunque no estuviera leído; repetirlo no hace nada más
        assertThat(api.delete(me + "/" + id, ana.token).status()).isEqualTo(204);
        assertThat(api.get(me, ana.token).node().size()).isEqualTo(before + 1);
        assertThat(api.get(me, ana.token).body()).doesNotContain(id);
        assertThat(api.get(me + "/unread-count", ana.token).node().get("unread").asLong()).isEqualTo(unread - 1);
        assertThat(api.delete(me + "/" + id, ana.token).status()).isEqualTo(404);
        // Borrarlo de la bandeja no anula el aviso al móvil que estaba pendiente; y nada sale por correo
        assertThat(status(first, ana, "SERVICIO_CONFIRMADO", "PUSH")).isEqualTo("PENDIENTE");
        deliveries.deliverDue();
        assertThat(email.to(ana.email)).isEmpty();

        // «Eliminar leídos»: solo los leídos y solo los suyos
        int evaBefore = api.get(me, eva.token).node().size();
        api.post(me + "/read-all", null, eva.token);
        String other = null;
        for (JsonNode n : api.get(me, ana.token).node()) {
            if (n.has("readAt")) {
                continue;
            }
            other = n.get("id").asString();
        }
        assertThat(api.delete(me + "/read", ana.token).status()).isEqualTo(204);
        assertThat(api.get(me, ana.token).body()).contains(other);
        api.post(me + "/read-all", null, ana.token);
        assertThat(api.delete(me + "/read", ana.token).status()).isEqualTo(204);
        assertThat(api.get(me, ana.token).node().size()).isZero();
        assertThat(api.get(me, eva.token).node().size()).isEqualTo(evaBefore);
    }

    @Test
    void reminderTheDayBeforeFromSixPmOnlyOnceAndItIsWithdrawnIfTheServiceChanges() {
        Worker ana = worker("Ana");
        String tomorrow = service("09:00", "11:00");
        assign(tomorrow, ana.id);
        String later = service(day.plusDays(1), "09:00", "11:00");
        assign(later, ana.id);
        LocalDate before = day.minusDays(1);

        clock.set(before.atTime(LocalTime.of(17, 59)).atZone(BusinessTime.ZONE).toInstant());
        reminders.sendDueReminders();
        assertThat(notices(ana, "SERVICIO_RECORDATORIO")).isZero();

        clock.set(before.atTime(LocalTime.of(18, 0)).atZone(BusinessTime.ZONE).toInstant());
        reminders.sendDueReminders();
        reminders.sendDueReminders(); // otra pasada (u otra instancia): no duplica
        clock.set(before.atTime(LocalTime.of(23, 55)).atZone(BusinessTime.ZONE).toInstant());
        reminders.sendDueReminders();
        assertThat(notices(ana, "SERVICIO_RECORDATORIO")).isEqualTo(1);
        assertThat(visibleBody(ana, "SERVICIO_RECORDATORIO", tomorrow)).contains("09:00–11:00").contains("Calle Sol 7");
        assertThat(status(tomorrow, ana, "SERVICIO_RECORDATORIO", "CORREO")).isNull();
        assertThat(notices(ana, "SERVICIO_RECORDATORIO")).isEqualTo(1);

        // Si se cancela, el recordatorio deja de verse en la app
        String other = service("16:00", "17:00");
        assign(other, ana.id);
        reminders.sendDueReminders();
        assertThat(visibleBody(ana, "SERVICIO_RECORDATORIO", other)).isNotNull();
        api.post("/api/v1/services/" + other + "/cancel", Map.of("reason", "Anulado"), admin);
        assertThat(visibleBody(ana, "SERVICIO_RECORDATORIO", other)).isNull();
        assertThat(visibleBody(ana, "SERVICIO_CANCELADO", other)).contains("se ha cancelado");

        // Cambio de horario: aviso al trabajador, el recordatorio viejo se retira y sale el de la hora nueva
        String moved = service("12:00", "13:00");
        assign(moved, ana.id);
        reminders.sendDueReminders();
        JsonNode detail = api.get("/api/v1/services/" + moved, admin).node();
        Res put = api.put("/api/v1/services/" + moved, Map.of("serviceTypeId", typeId, "date", day.toString(),
            "startTime", "13:30", "endTime", "14:30", "version", detail.get("version").asLong()), admin);
        assertThat(put.status()).as(put.body()).isEqualTo(200);
        assertThat(visibleBody(ana, "SERVICIO_MODIFICADO", moved)).contains("13:30").contains("Antes:").contains("12:00");
        assertThat(visibleBody(ana, "SERVICIO_RECORDATORIO", moved)).isNull();
        reminders.sendDueReminders();
        assertThat(visibleBody(ana, "SERVICIO_RECORDATORIO", moved)).contains("13:30");
        // Otros cambios (instrucciones) también se avisan
        detail = api.get("/api/v1/services/" + moved, admin).node();
        api.put("/api/v1/services/" + moved, Map.of("serviceTypeId", typeId, "date", day.toString(),
            "startTime", "13:30", "endTime", "14:30", "instructions", "Llevar la silla de ruedas",
            "version", detail.get("version").asLong()), admin);
        assertThat(jdbc.queryForObject("select count(*) from notification where kind = 'SERVICIO_MODIFICADO' "
            + "and service_id = ?::uuid and body like '%instrucciones%'", Integer.class, moved)).isEqualTo(1);
    }

    @Test
    void aTransferReminderCarriesPickupDestinationAndClientAndTheOfficeSeesItsState() {
        Worker ana = worker("Ana");
        String transferType = jdbc.queryForObject("select id::text from service_type where code = 'TRASLADO'", String.class);
        Res created = api.post("/api/v1/services", Map.of("careRecipientId", recipientId, "serviceTypeId", transferType,
            "date", day.toString(), "startTime", "08:30", "destination", "Hospital de Cruces, Barakaldo",
            "instructions", "Lleva el informe médico"), admin);
        assertThat(created.status()).as(created.body()).isEqualTo(201);
        String s = created.text("id");
        assertThat(created.node().get("destination").asString()).isEqualTo("Hospital de Cruces, Barakaldo");
        assertThat(created.node().get("typeCategory").asString()).isEqualTo("TRASLADO");

        LocalDate before = day.minusDays(1);
        clock.set(before.atTime(LocalTime.of(10, 0)).atZone(BusinessTime.ZONE).toInstant());
        // La oficina ve el traslado sin trabajador: aún no hay a quién recordar
        JsonNode pending = transferReminder(s);
        assertThat(pending.get("status").asString()).isEqualTo("SIN_TRABAJADOR");
        assign(s, ana.id);
        pending = transferReminder(s);
        assertThat(pending.get("status").asString()).isEqualTo("PROGRAMADO");
        assertThat(pending.get("workerName").asString()).isEqualTo(ana.name);
        assertThat(Instant.parse(pending.get("sendAt").asString()))
            .isEqualTo(before.atTime(LocalTime.of(18, 0)).atZone(BusinessTime.ZONE).toInstant());

        clock.set(before.atTime(LocalTime.of(18, 5)).atZone(BusinessTime.ZONE).toInstant());
        reminders.sendDueReminders();
        reminders.sendDueReminders();
        assertThat(notices(ana, "SERVICIO_RECORDATORIO")).isEqualTo(1);
        String body = visibleBody(ana, "SERVICIO_RECORDATORIO", s);
        assertThat(body).contains("Hora de recogida: 08:30").contains("Recogida: Calle Sol 7")
            .contains("Destino: Hospital de Cruces, Barakaldo").contains("Cliente: Familia Avisos")
            .contains("Persona: Dolores Avisos").contains("Indicaciones: Lleva el informe médico");
        assertThat(jdbc.queryForObject("select title from notification where kind = 'SERVICIO_RECORDATORIO' "
            + "and service_id = ?::uuid", String.class, s)).isEqualTo("Recordatorio de traslado: mañana");
        assertThat(transferReminder(s).get("status").asString()).isEqualTo("ENVIADO");
        assertThat(api.get("/api/v1/reminders/transfers?days=14", ana.token).status()).isEqualTo(403);
    }

    @Test
    void aWorkerWhoCanNoLongerDoAServiceGivesItBackWithAReasonAndTheOfficeReassignsIt() {
        Worker ana = worker("Ana");
        Worker beto = worker("Beto");
        String s = service("10:00", "12:00");
        api.post("/api/v1/services/" + s + "/publish", null, admin);
        assertThat(api.post("/api/v1/workers/me/offers/" + offerId(ana, s) + "/accept", Map.of(), ana.token).status())
            .isEqualTo(200);
        // La segunda que intenta aceptar el mismo servicio no lo consigue: nunca dos trabajadores en uno
        assertThat(api.get("/api/v1/workers/me/offers", beto.token).body()).doesNotContain(s);

        String giveUp = "/api/v1/workers/me/services/" + s + "/give-up";
        assertThat(api.post(giveUp, Map.of("reason", ""), ana.token).status()).isEqualTo(400);
        assertThat(api.post(giveUp, Map.of("reason", "no"), ana.token).status()).isEqualTo(400);
        assertThat(api.post(giveUp, Map.of("reason", "Tengo médico"), beto.token).status()).isEqualTo(404);
        assertThat(api.post(giveUp, Map.of("reason", "Tengo cita médica a esa hora"), ana.token).status())
            .isEqualTo(204);
        assertThat(api.post(giveUp, Map.of("reason", "Tengo cita médica a esa hora"), ana.token).status())
            .as("ya no es suyo").isEqualTo(404);

        // Vuelve a estar pendiente de asignar, con el historial de quién lo dejó y por qué
        JsonNode detail = api.get("/api/v1/services/" + s, admin).node();
        assertThat(detail.get("status").asString()).isEqualTo("PENDIENTE");
        JsonNode gone = null;
        for (JsonNode a : detail.get("assignments")) {
            if ("DESISTIDA".equals(a.get("status").asString())) {
                gone = a;
            }
        }
        assertThat(gone).isNotNull();
        assertThat(gone.get("workerName").asString()).isEqualTo(ana.name);
        assertThat(gone.get("responseNote").asString()).isEqualTo("Tengo cita médica a esa hora");
        assertThat(api.get("/api/v1/services/" + s + "/history", admin).body())
            .contains("SERVICIO_DEJADO_POR_TRABAJADOR").contains("Tengo cita médica a esa hora");
        assertThat(api.get("/api/v1/notifications/me", admin).body())
            .contains(ana.name + " no puede realizar un servicio").contains("Motivo: Tengo cita médica a esa hora");
        assertThat(api.get("/api/v1/workers/me/services?from=" + day + "&to=" + day, ana.token).body()).doesNotContain(s);

        // La oficina lo asigna a otra persona, que recibe el aviso en la app
        assign(s, beto.id);
        assertThat(visibleBody(beto, "SERVICIO_CONFIRMADO", s)).isNotNull();
        assertThat(jdbc.queryForObject("select count(*) from service_assignment where service_id = ?::uuid "
            + "and status = 'ACTIVA'", Integer.class, s)).isEqualTo(1);
        // Un servicio ya iniciado no se puede devolver
        clock.set(day.atTime(LocalTime.of(9, 50)).atZone(BusinessTime.ZONE).toInstant());
        assertThat(api.post("/api/v1/workers/me/services/" + s + "/check-in", Map.of(), beto.token).status())
            .isEqualTo(200);
        Res started = api.post(giveUp, Map.of("reason", "Me he puesto enferma"), beto.token);
        assertThat(started.status()).isEqualTo(422);
    }

    @Test
    void twoInstancesDeliveringAtTheSameTimeSendEachMessageOnce() throws Exception {
        List<Worker> team = new java.util.ArrayList<>();
        List<String> devices = new java.util.ArrayList<>();
        for (int i = 0; i < 6; i++) {
            Worker w = worker("Equipo " + i);
            String device = UUID.randomUUID().toString();
            subscribe(w, PUSH.endpoint(device), WebPushTestKeys.generate());
            team.add(w);
            devices.add(device);
        }
        for (String hour : List.of("08:00", "10:00", "12:00", "14:00", "16:00")) {
            String s = service(hour, LocalTime.parse(hour).plusHours(1).toString());
            api.post("/api/v1/services/" + s + "/publish", null, admin);
        }
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> runs = new java.util.ArrayList<>();
        for (int i = 0; i < 4; i++) {
            runs.add(pool.submit(() -> {
                go.await();
                int total = 0;
                int n;
                while ((n = deliveries.deliverDue()) > 0) {
                    total += n;
                }
                return total;
            }));
        }
        go.countDown();
        int processed = 0;
        for (Future<Integer> f : runs) {
            processed += f.get();
        }
        pool.shutdown();
        for (int i = 0; i < team.size(); i++) {
            assertThat(PUSH.at(devices.get(i))).as(team.get(i).name).hasSize(5);
        }
        assertThat(processed).isGreaterThanOrEqualTo(30);
    }

    // ------------------------------------------------------------------ auxiliares

    private Res subscribe(Worker w, String endpoint, WebPushTestKeys keys) {
        return api.post("/api/v1/notifications/me/push-subscriptions", Map.of("endpoint", endpoint,
            "keys", Map.of("p256dh", B64.encodeToString(keys.publicKey()), "auth", B64.encodeToString(keys.auth()))),
            w.token);
    }

    @Test
    void welcomeEmailCarriesTheProvisionalPasswordOnlyByEmailAndForcesAChangeAndCanBeResent() {
        String mail = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String id = api.post("/api/v1/workers", Map.of("fullName", "Prueba Bienvenida", "taxId", dni(), "email", mail),
            admin).text("id");

        // Sin acceso todavía no se puede enviar la bienvenida
        assertThat(api.post("/api/v1/workers/" + id + "/welcome", null, admin).status()).isEqualTo(409);

        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        // Mientras está pendiente, el texto privado existe solo en el envío por correo
        assertThat(privateNotes(mail)).singleElement().asString().contains(PWD);
        deliveries.deliverDue();
        List<String[]> sent = email.to(mail);
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0)[1]).isEqualTo(WELCOME_SUBJECT);
        assertThat(sent.get(0)[2]).startsWith("Hola, Prueba Bienvenida:")
            .contains("Tu usuario es este correo: " + mail)
            .contains("Tu contraseña provisional es: " + PWD)
            .contains("Ábrelo en la aplicación: https://app.pv.test/cambiar-contrasena")
            .doesNotContain("null");
        // Enviado: el texto privado se borra; el aviso de la app nunca lo tuvo
        assertThat(privateNotes(mail)).containsOnlyNulls();
        assertThat(jdbc.queryForObject("select count(*) from notification n join app_user u on u.id = "
            + "n.recipient_user_id where u.email = ? and n.body like ?", Integer.class, mail, "%" + PWD + "%"))
            .isZero();

        String token = api.login(mail, PWD);
        var me = api.get("/api/v1/auth/me", token).node();
        assertThat(me.get("mustChangePassword").asBoolean()).isTrue();
        assertThat(api.get("/api/v1/notifications/me", token).node().get(0).get("kind").asString()).isEqualTo("BIENVENIDA");
        assertThat(api.get("/api/v1/notifications/me", token).body()).doesNotContain(PWD);

        // La oficina la reenvía: contraseña provisional nueva por correo; la anterior deja de servir
        assertThat(api.post("/api/v1/workers/" + id + "/welcome", null, admin).status()).isEqualTo(200);
        deliveries.deliverDue();
        assertThat(email.to(mail)).extracting(m -> m[1]).containsExactly(WELCOME_SUBJECT, WELCOME_SUBJECT);
        String resent = email.to(mail).get(1)[2];
        String provisional = resent.substring(resent.indexOf("provisional es: ") + 16).lines().findFirst().orElseThrow();
        assertThat(provisional).hasSize(14).isNotEqualTo(PWD);
        assertThat(api.post("/api/v1/auth/login", Map.of("email", mail, "password", PWD), null).status())
            .isEqualTo(401);
        String token2 = api.login(mail, provisional);
        assertThat(api.get("/api/v1/auth/me", token2).node().get("mustChangePassword").asBoolean()).isTrue();

        // Al cambiarla, ya no se le pide más
        assertThat(api.post("/api/v1/auth/password",
            Map.of("currentPassword", provisional, "newPassword", "mi frase nueva 2026"), token2).status())
            .isEqualTo(204);
        String token3 = api.login(mail, "mi frase nueva 2026");
        assertThat(api.get("/api/v1/auth/me", token3).node().get("mustChangePassword").asBoolean()).isFalse();
        assertThat(jdbc.queryForObject("select count(*) from audit_log where action = 'TRABAJADOR_BIENVENIDA_ENVIADA' "
            + "and entity_id = ?", Integer.class, id)).isEqualTo(1);
        assertThat(privateNotes(mail)).containsOnlyNulls();
        email.sent.removeIf(m -> m[0].equals(mail));
    }

    @Test
    void changingTheEmailOfAWorkerWithAccessAlsoChangesHerLoginAndTheWelcomeGoesToTheNewAddress() {
        String old = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String taxId = dni();
        String id = api.post("/api/v1/workers", Map.of("fullName", "Prueba Cambio", "taxId", taxId, "email", old), admin)
            .text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        deliveries.deliverDue();
        email.sent.removeIf(m -> m[0].equals(old));

        String fresh = "n-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        long version = api.get("/api/v1/workers/" + id, admin).node().get("version").asLong();
        assertThat(api.put("/api/v1/workers/" + id, Map.of("fullName", "Prueba Cambio Nuevo", "taxId", taxId,
            "email", fresh, "version", version), admin).status()).isEqualTo(200);

        // Entra con el correo nuevo; el antiguo deja de valer
        assertThat(api.login(fresh, PWD)).isNotBlank();
        assertThat(api.post("/api/v1/auth/login", Map.of("email", old, "password", PWD), null).status()).isEqualTo(401);
        assertThat(jdbc.queryForObject("select full_name from app_user where email = ?", String.class, fresh))
            .isEqualTo("Prueba Cambio Nuevo");

        // La bienvenida va a la dirección nueva y dice el usuario correcto
        assertThat(api.post("/api/v1/workers/" + id + "/welcome", null, admin).status()).isEqualTo(200);
        deliveries.deliverDue();
        assertThat(email.to(old)).isEmpty();
        assertThat(email.to(fresh)).hasSize(1);
        assertThat(email.to(fresh).get(0)[2]).contains("Tu usuario es este correo: " + fresh);
        email.sent.removeIf(m -> m[0].equals(fresh));

        // El correo de otra cuenta no se puede usar: no cambia nada
        version = api.get("/api/v1/workers/" + id, admin).node().get("version").asLong();
        assertThat(api.put("/api/v1/workers/" + id, Map.of("fullName", "Prueba Cambio Nuevo", "taxId", taxId,
            "email", "jefa@pv.test", "version", version), admin).status()).isEqualTo(409);
        assertThat(api.get("/api/v1/workers/" + id, admin).node().get("email").asString()).isEqualTo(fresh);
        assertThat(jdbc.queryForObject("select count(*) from app_user where email = ?", Integer.class, fresh)).isEqualTo(1);
    }

    private List<String> privateNotes(String mail) {
        return jdbc.queryForList("select d.private_note from notification_delivery d join notification n on "
            + "n.id = d.notification_id join app_user u on u.id = n.recipient_user_id where u.email = ? "
            + "and d.channel = 'CORREO'", String.class, mail);
    }

    @Test
    void ifTheWelcomeEmailCannotBeSentTheOfficeSeesItAndGetsTheProvisionalPasswordToDictate() {
        String mail = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String id = api.post("/api/v1/workers", Map.of("fullName", "Prueba Sin Correo", "taxId", dni(), "email", mail),
            admin).text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        deliveries.deliverDue();
        JsonNode sent = api.get("/api/v1/workers/" + id, admin).node().get("welcomeEmail");
        assertThat(sent.get("status").asString()).isEqualTo("ENVIADO");
        assertThat(api.get("/api/v1/workers/" + id, admin).node().get("emailConfigured").asBoolean()).isTrue();
        email.sent.removeIf(m -> m[0].equals(mail));

        // El proveedor de correo falla (p. ej. Brevo mal configurado): la contraseña provisional nueva ya está puesta
        email.down.set(true);
        JsonNode resent = api.post("/api/v1/workers/" + id + "/welcome", null, admin).node();
        String provisional = resent.get("provisionalPassword").asString();
        assertThat(provisional).hasSize(14);
        assertThat(resent.get("worker").get("id").asString()).isEqualTo(id);
        deliveries.deliverDue();
        JsonNode failing = api.get("/api/v1/workers/" + id, admin).node().get("welcomeEmail");
        assertThat(failing.get("status").asString()).isEqualTo("PENDIENTE"); // se reintenta
        assertThat(failing.get("lastError").asString()).contains("SMTP no disponible");
        assertThat(failing.has("sentAt")).isFalse();
        assertThat(email.to(mail)).isEmpty();

        // La oficina dicta la provisional y la trabajadora puede entrar con ella
        assertThat(api.login(mail, provisional)).isNotBlank();
        // La vista de la propia trabajadora no muestra el estado de los correos
        email.down.set(false);
        deliveries.deliverDue();
    }

    private List<String> deliveryStatuses(String serviceId, Worker w) {
        return jdbc.queryForList("select d.status from notification_delivery d join notification n on n.id = "
            + "d.notification_id where n.service_id = ?::uuid and n.recipient_user_id = ?::uuid", String.class,
            serviceId, w.userId);
    }

    private String deliveryStatus(String serviceId, Worker w, String channel) {
        return delivery(serviceId, w, channel).get("status").toString();
    }

    private Map<String, Object> delivery(String serviceId, Worker w, String channel) {
        return jdbc.queryForMap("select d.* from notification_delivery d join notification n on n.id = d.notification_id "
            + "where n.service_id = ?::uuid and n.recipient_user_id = ?::uuid and d.channel = ? "
            + "and n.kind = 'SERVICIO_DISPONIBLE'", serviceId, w.userId, channel);
    }

    private String status(String serviceId, Worker w, String kind, String channel) {
        List<String> s = jdbc.queryForList("select d.status from notification_delivery d join notification n on "
            + "n.id = d.notification_id where n.service_id = ?::uuid and n.recipient_user_id = ?::uuid "
            + "and n.kind = ? and d.channel = ?", String.class, serviceId, w.userId, kind, channel);
        return s.isEmpty() ? null : s.get(0);
    }

    private int notices(Worker w, String kind) {
        return jdbc.queryForObject("select count(*) from notification where recipient_user_id = ?::uuid and kind = ?",
            Integer.class, w.userId, kind);
    }

    private String offerId(Worker w, String serviceId) {
        for (JsonNode o : api.get("/api/v1/workers/me/offers", w.token).node()) {
            if (serviceId.equals(o.get("serviceId").asString())) {
                return o.get("assignmentId").asString();
            }
        }
        throw new AssertionError("Sin propuesta para " + w.name);
    }

    private void assign(String serviceId, String workerId) {
        Res r = api.post("/api/v1/services/" + serviceId + "/assign", Map.of("workerId", workerId), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    private String service(String from, String to) {
        return service(day, from, to);
    }

    private String service(LocalDate on, String from, String to) {
        Res r = api.post("/api/v1/services", Map.of("careRecipientId", recipientId, "serviceTypeId", typeId,
            "date", on.toString(), "startTime", from, "endTime", to), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        return r.text("id");
    }

    private static String dni() {
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        return n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
    }

    /** Texto del aviso visible en la app (no retirado) de ese tipo y servicio; nulo si no hay. */
    private String visibleBody(Worker w, String kind, String serviceId) {
        List<String> b = jdbc.queryForList("select body from notification where recipient_user_id = ?::uuid "
            + "and kind = ? and service_id = ?::uuid and deleted_at is null order by created_at desc", String.class,
            w.userId, kind, serviceId);
        return b.isEmpty() ? null : b.get(0);
    }

    private JsonNode transferReminder(String serviceId) {
        for (JsonNode r : api.get("/api/v1/reminders/transfers?days=14", admin).node()) {
            if (serviceId.equals(r.get("serviceId").asString())) {
                return r;
            }
        }
        throw new AssertionError("El traslado no aparece en los recordatorios");
    }

    /** Trabajador con correo al que se da acceso (sin entregar la bienvenida). @return su correo */
    private String newWorkerWithAccess(String name) {
        String mail = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String id = api.post("/api/v1/workers", Map.of("fullName", "Prueba " + name, "taxId", dni(), "email", mail),
            admin).text("id");
        assertThat(api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin).status()).isEqualTo(200);
        return mail;
    }

    private Map<String, Object> welcomeDelivery(String mail) {
        return jdbc.queryForMap("select d.* from notification_delivery d join notification n on n.id = d.notification_id "
            + "join app_user u on u.id = n.recipient_user_id where u.email = ? and n.kind = 'BIENVENIDA' "
            + "and d.channel = 'CORREO'", mail);
    }

    private Worker worker(String name) {
        String email = "w-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        String fullName = "Prueba " + name + " " + email.substring(2, 6);
        String id = api.post("/api/v1/workers", Map.of("fullName", fullName, "taxId", dni(), "email", email), admin)
            .text("id");
        api.post("/api/v1/workers/" + id + "/access", Map.of("password", PWD), admin);
        // Al darle acceso recibe la bienvenida; se entrega y se retira para que cada prueba cuente solo lo suyo
        deliveries.deliverDue();
        assertThat(this.email.to(email)).extracting(m -> m[1]).containsExactly(WELCOME_SUBJECT);
        this.email.sent.removeIf(m -> m[0].equals(email));
        String userId = jdbc.queryForObject("select id::text from app_user where email = ?", String.class, email);
        return new Worker(id, fullName, email, api.login(email, PWD), userId);
    }
}
