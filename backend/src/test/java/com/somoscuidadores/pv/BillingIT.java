package com.somoscuidadores.pv;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.somoscuidadores.pv.shared.time.BusinessTime;
import com.somoscuidadores.pv.support.ApiClient;
import com.somoscuidadores.pv.support.ApiClient.Res;
import com.somoscuidadores.pv.support.MovableClock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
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
 * Fase 8 de extremo a extremo: tarifas, festivos, liquidación de trabajador y cobro a cliente por separado, con
 * incidencias, ajustes, instantánea, sin doble contabilización (también concurrente) y exportación CSV.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "app.bootstrap.admin.email=jefa@pv.test",
    "app.bootstrap.admin.password=" + BillingIT.ADMIN_PASSWORD
})
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@Import(BillingIT.TestBeans.class)
class BillingIT {

    static final String ADMIN_PASSWORD = "arranque seguro 2026!";
    static final String PWD = "contraseña de prueba 1";
    // Día laborable: en sábado o domingo el cliente paga la tarifa de fin de semana (V11) y los importes cambian
    static final LocalDate DAY = weekday(LocalDate.now(BusinessTime.ZONE).plusDays(3));

    static LocalDate weekday(LocalDate d) {
        while (d.getDayOfWeek() == java.time.DayOfWeek.SATURDAY || d.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) {
            d = d.plusDays(1);
        }
        return d;
    }
    static boolean generalRateCreated;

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

    ApiClient api;
    String admin;
    String typeId;

    @BeforeEach
    void setUp() {
        clock.set(null);
        api = new ApiClient(port, json);
        admin = api.login("jefa@pv.test", ADMIN_PASSWORD);
        typeId = api.get("/api/v1/service-types", admin).node().get(0).get("id").asString();
        if (!generalRateCreated) {
            // Tarifa general de trabajadores: 12 €/h y 0,25 €/km
            Res r = api.post("/api/v1/rates", Map.of("party", "TRABAJADOR", "hourlyAmount", 12, "perKmAmount", 0.25,
                "validFrom", DAY.minusDays(30).toString()), admin);
            assertThat(r.status()).as(r.body()).isEqualTo(201);
            generalRateCreated = true;
        }
    }

    @Test
    void workerAndClientAreSettledSeparatelyWithIssuesAdjustmentsAndASnapshot() {
        Home a = home("Liquidación A", "Calle Luna 5");
        Home b = home("Liquidación B", "Calle Sol 9");
        String w = worker("Liquidada");
        Res clientRate = api.post("/api/v1/rates", Map.of("party", "CLIENTE", "partyId", a.clientId,
            "hourlyAmount", 20, "perKmAmount", 0.4, "validFrom", DAY.toString()), admin);
        assertThat(clientRate.status()).as(clientRate.body()).isEqualTo(201);

        String s1 = assigned(a, "09:00", "11:00", w);
        String s2 = assigned(b, "12:00", "14:00", w);
        at("15:00");
        hours(s1, "09:00", "11:07", null);   // 127 min reales → 120 pagados
        hours(s2, "12:00", "14:08", 10);     // 128 min reales → 135 pagados; 10 km durante el servicio

        // Liquidación del trabajador: el desplazamiento A→B no tiene km (sin proveedor de mapas) → incidencia
        JsonNode draft = createSettlement("TRABAJADOR", w, 201).node();
        String id = draft.get("id").asString();
        assertThat(draft.get("status").asString()).isEqualTo("BORRADOR");
        assertThat(draft.get("lines").size()).isEqualTo(2);
        assertThat(draft.get("lines").get(1).get("issues").toString()).contains("km por revisar");
        assertThat(api.post("/api/v1/settlements/" + id + "/approve", Map.of("version",
            draft.get("version").asLong()), admin).body()).contains("con incidencias");

        // Se revisan los km (5 de desplazamiento + 10 declarados) y se recalcula
        for (JsonNode m : api.get("/api/v1/mileage?serviceId=" + s2, admin).node()) {
            double km = "DESPLAZAMIENTO".equals(m.get("kind").asString()) ? 5 : 10;
            assertThat(api.put("/api/v1/mileage/" + m.get("id").asString() + "/authorized", Map.of("km", km,
                "reason", "Revisado", "version", m.get("version").asLong()), admin).status()).isEqualTo(200);
        }
        JsonNode recalculated = api.post("/api/v1/settlements/" + id + "/recalculate", null, admin).node();
        JsonNode l1 = recalculated.get("lines").get(0);
        JsonNode l2 = recalculated.get("lines").get(1);
        assertThat(l1.get("minutes").asInt()).isEqualTo(120);
        assertThat(l1.get("total").decimalValue()).isEqualByComparingTo("24.00");
        assertThat(l2.get("minutes").asInt()).isEqualTo(135);
        assertThat(l2.get("km").decimalValue()).isEqualByComparingTo("15.00");
        assertThat(l2.get("total").decimalValue()).isEqualByComparingTo("30.75"); // 27 + 15 km × 0,25
        assertThat(l2.get("issues").size()).isZero();
        assertThat(recalculated.get("total").decimalValue()).isEqualByComparingTo("54.75");

        JsonNode adjusted = api.post("/api/v1/settlements/" + id + "/adjustments", Map.of("amount", -4.75,
            "reason", "Anticipo de noviembre"), admin).node();
        assertThat(adjusted.get("total").decimalValue()).isEqualByComparingTo("50.00");
        JsonNode approved = api.post("/api/v1/settlements/" + id + "/approve", Map.of("version",
            adjusted.get("version").asLong()), admin).node();
        assertThat(approved.get("status").asString()).isEqualTo("APROBADA");
        assertThat(api.post("/api/v1/settlements/" + id + "/adjustments", Map.of("amount", 1, "reason", "x"), admin)
            .status()).isEqualTo(422);

        // Sin doble contabilización: esos servicios ya no entran en otra liquidación del trabajador
        assertThat(createSettlement("TRABAJADOR", w, 422).body()).contains("sin-servicios");

        // Cobro al cliente, por separado y con su tarifa: horas reales redondeadas (127 min → 120)
        JsonNode clientA = createSettlement("CLIENTE", a.clientId, 201).node();
        assertThat(clientA.get("lines").get(0).get("minutes").asInt()).isEqualTo(120);
        assertThat(clientA.get("total").decimalValue()).isEqualByComparingTo("40.00");
        // El cliente B no tiene tarifa propia: se aplica la general (24,20 €/h, 0,50 €/km). 128 min → 135;
        // los 10 km durante el servicio se cobran; el desplazamiento no
        JsonNode clientB = createSettlement("CLIENTE", b.clientId, 201).node();
        assertThat(clientB.get("lines").get(0).get("issues").size()).isZero();
        assertThat(clientB.get("lines").get(0).get("minutes").asInt()).isEqualTo(135);
        assertThat(clientB.get("lines").get(0).get("km").decimalValue()).isEqualByComparingTo("10.00");
        assertThat(clientB.get("total").decimalValue()).isEqualByComparingTo("59.45"); // 2,25 × 24,20 + 5,00

        // Anular libera los servicios para otra relación de cobro
        JsonNode cancelled = api.post("/api/v1/settlements/" + clientB.get("id").asString() + "/cancel",
            Map.of("version", clientB.get("version").asLong(), "reason", "Periodo equivocado"), admin).node();
        assertThat(cancelled.get("status").asString()).isEqualTo("ANULADA");
        createSettlement("CLIENTE", b.clientId, 201);

        // Instantánea: cambiar la tarifa del cliente no altera una relación aprobada
        String clientAId = clientA.get("id").asString();
        api.post("/api/v1/settlements/" + clientAId + "/approve", Map.of("version", clientA.get("version").asLong()),
            admin);
        JsonNode rate = clientRate.node();
        String rateUrl = "/api/v1/rates/" + rate.get("id").asString();
        assertThat(api.get("/api/v1/rates?party=CLIENTE", admin).body()).contains("\"usedUntil\":\"" + DAY + "\"");
        // Ya se aplicó a servicios realizados: no se cambian sus precios hacia atrás
        Res backwards = api.put(rateUrl, Map.of("hourlyAmount", 99, "perKmAmount", 0.4, "validFrom", DAY.toString(),
            "version", rate.get("version").asLong()), admin);
        assertThat(backwards.status()).isEqualTo(422);
        assertThat(backwards.body()).contains("tarifa-en-uso");
        assertThat(api.put(rateUrl, Map.of("hourlyAmount", 99, "perKmAmount", 0.4, "validFrom", DAY.toString(),
            "effectiveFrom", DAY.toString(), "version", rate.get("version").asLong()), admin).status()).isEqualTo(400);
        // Precios nuevos desde el día siguiente: la tarifa anterior se cierra y lo realizado conserva su precio
        JsonNode successor = api.put(rateUrl, Map.of("hourlyAmount", 99, "perKmAmount", 0.4,
            "validFrom", DAY.toString(), "effectiveFrom", DAY.plusDays(1).toString(),
            "version", rate.get("version").asLong()), admin).node();
        assertThat(successor.get("id").asString()).isNotEqualTo(rate.get("id").asString());
        assertThat(successor.get("validFrom").asString()).isEqualTo(DAY.plusDays(1).toString());
        assertThat(successor.get("hourlyAmount").decimalValue()).isEqualByComparingTo("99");
        assertThat(jdbc.queryForObject("select valid_to::text from rate where id = ?::uuid", String.class,
            rate.get("id").asString())).isEqualTo(DAY.toString());
        JsonNode bill = api.get("/api/v1/billing/services/" + s1, admin).node();
        assertThat(bill.toString()).doesNotContain("99.00");
        assertThat(api.get("/api/v1/settlements/" + clientAId, admin).node().get("total").decimalValue())
            .isEqualByComparingTo("40.00");
        assertThatThrownBy(() -> jdbc.update("update settlement_line set total = 1 where settlement_id = ?::uuid",
            clientAId)).hasMessageContaining("no se modifican");

        // Pagada y exportada
        JsonNode paid = api.post("/api/v1/settlements/" + id + "/pay", Map.of("version",
            approved.get("version").asLong(), "method", "TRANSFERENCIA"), admin).node();
        assertThat(paid.get("status").asString()).isEqualTo("PAGADA");
        assertThat(api.post("/api/v1/settlements/" + id + "/cancel", Map.of("version", paid.get("version").asLong(),
            "reason", "x"), admin).status()).isEqualTo(422);
        Res csv = api.get("/api/v1/settlements/" + id + "/export.csv", admin);
        assertThat(csv.status()).isEqualTo(200);
        assertThat(csv.body()).startsWith("﻿").contains("Liquidación de trabajador", "54,75", "-4,75",
            "Anticipo de noviembre", "TOTAL;50,00", "no es una nómina");
        assertThat(api.get("/api/v1/settlements?party=TRABAJADOR&status=PAGADA", admin).body()).contains(id);
    }

    @Test
    void concurrentSettlementsOfTheSameServicesOnlyOneSucceeds() throws Exception {
        Home a = home("Concurrente", "Calle Mar 1");
        String w = worker("Concurrente");
        String s = assigned(a, "16:00", "18:00", w);
        at("19:00");
        hours(s, "16:00", "18:00", null);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(3);
        List<Future<Integer>> results = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            results.add(pool.submit(() -> {
                go.await();
                return api.post("/api/v1/settlements", Map.of("party", "TRABAJADOR", "partyId", w,
                    "from", DAY.toString(), "to", DAY.toString()), admin).status();
            }));
        }
        go.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> f : results) {
            codes.add(f.get());
        }
        pool.shutdown();
        assertThat(codes).containsOnlyOnce(201);
        assertThat(jdbc.queryForObject("select count(*) from settlement_line where service_id = ?::uuid and active",
            Integer.class, s)).isEqualTo(1);
    }

    @Test
    void housesAndTransfersHaveTheirOwnStandardRatesAndAParticularClientRateWins() {
        JsonNode types = api.get("/api/v1/service-types", admin).node();
        String house = null;
        String transfer = null;
        for (JsonNode t : types) {
            if ("SERVICIO_CASA".equals(t.get("code").asString())) {
                house = t.get("id").asString();
                assertThat(t.get("category").asString()).isEqualTo("CASA");
            }
            if ("TRASLADO".equals(t.get("code").asString())) {
                transfer = t.get("id").asString();
            }
        }
        assertThat(house).isNotNull();
        assertThat(transfer).isNotNull();
        // Un tipo nuevo se crea dentro de un grupo
        assertThat(api.post("/api/v1/service-types", Map.of("name", "Limpieza " + UUID.randomUUID().toString()
            .substring(0, 6), "category", "CASA"), admin).node().get("category").asString()).isEqualTo("CASA");

        Home standard = home("Tarifa estándar", "Calle Mayor 1");
        Home particular = home("Tarifa particular", "Calle Mayor 2");
        String w = worker("Grupos");
        String day = DAY.plusDays(7).toString();
        for (Object[] r : new Object[][] {{"CASA", 18}, {"TRASLADO", 21}}) {
            Res created = api.post("/api/v1/rates", Map.of("party", "CLIENTE", "serviceCategory", r[0],
                "hourlyAmount", r[1], "perKmAmount", 0.5, "validFrom", day, "validTo", day), admin);
            assertThat(created.status()).as(created.body()).isEqualTo(201);
            assertThat(created.node().get("categoryName").asString()).isNotBlank();
        }
        assertThat(api.post("/api/v1/rates", Map.of("party", "CLIENTE", "serviceCategory", "CASA",
            "serviceTypeId", house, "hourlyAmount", 1, "perKmAmount", 0, "validFrom", day), admin).status())
            .isEqualTo(400);
        assertThat(api.post("/api/v1/rates", Map.of("party", "CLIENTE", "serviceCategory", "CASA",
            "hourlyAmount", 19, "perKmAmount", 0.5, "validFrom", day), admin).status()).isEqualTo(409);
        assertThat(api.post("/api/v1/rates", Map.of("party", "CLIENTE", "partyId", particular.clientId,
            "hourlyAmount", 30, "perKmAmount", 0.5, "validFrom", day, "validTo", day), admin).status()).isEqualTo(201);

        String houseA = serviceOn(standard, house, day, "09:00", "11:00", w);
        String transferA = serviceOn(standard, transfer, day, "12:00", "14:00", w);
        String houseB = serviceOn(particular, house, day, "15:00", "17:00", w);
        clock.set(ZonedDateTime.of(DAY.plusDays(7), LocalTime.parse("20:00"), BusinessTime.ZONE).toInstant());
        for (String[] s : new String[][] {{houseA, "09:00", "11:00"}, {transferA, "12:00", "14:00"},
            {houseB, "15:00", "17:00"}}) {
            Res r = api.put("/api/v1/services/" + s[0] + "/execution", Map.of("date", day, "startTime", s[1],
                "endTime", s[2], "reason", "Parte en papel"), admin);
            assertThat(r.status()).as(r.body()).isEqualTo(200);
        }
        assertThat(clientTotal(houseA)).isEqualByComparingTo("36.00");    // 2 h × 18 € (casas)
        assertThat(clientTotal(transferA)).isEqualByComparingTo("42.00"); // 2 h × 21 € (traslados)
        assertThat(clientTotal(houseB)).isEqualByComparingTo("60.00");    // 2 h × 30 € (tarifa particular)
    }

    private java.math.BigDecimal clientTotal(String serviceId) {
        return api.get("/api/v1/billing/services/" + serviceId, admin).node().get("client").get("line").get("total")
            .decimalValue();
    }

    private String serviceOn(Home h, String type, String date, String from, String to, String workerId) {
        Res r = api.post("/api/v1/services", Map.of("careRecipientId", h.recipientId, "serviceTypeId", type,
            "date", date, "startTime", from, "endTime", to), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        assertThat(api.post("/api/v1/services/" + r.text("id") + "/assign", Map.of("workerId", workerId), admin)
            .status()).isEqualTo(200);
        return r.text("id");
    }

    @Test
    void ratesCannotOverlapHolidaysAreManagedAndOnlyAdministrationSeesMoney() {
        Res overlap = api.post("/api/v1/rates", Map.of("party", "TRABAJADOR", "hourlyAmount", 15, "perKmAmount", 0.3,
            "validFrom", DAY.toString()), admin);
        assertThat(overlap.status()).isEqualTo(409);
        assertThat(overlap.body()).contains("tarifa-solapada");
        assertThat(api.post("/api/v1/rates", Map.of("party", "TRABAJADOR", "hourlyAmount", -1, "perKmAmount", 0,
            "validFrom", DAY.toString()), admin).status()).isEqualTo(400);

        int year = DAY.getYear() + 1;
        String day = year + "-12-25";
        assertThat(api.post("/api/v1/holidays", Map.of("day", day, "name", "Navidad"), admin).status()).isEqualTo(201);
        assertThat(api.post("/api/v1/holidays", Map.of("day", day, "name", "Navidad"), admin).status()).isEqualTo(409);
        assertThat(api.get("/api/v1/holidays?year=" + year, admin).body()).contains("Navidad");
        assertThat(api.delete("/api/v1/holidays/" + day, admin).status()).isEqualTo(204);
        assertThat(api.get("/api/v1/holidays?year=" + year, admin).node().size()).isZero();

        String email = "c-" + UUID.randomUUID().toString().substring(0, 8) + "@pv.test";
        api.post("/api/v1/users", Map.of("email", email, "fullName", "Coordinación", "role", "COORDINADOR",
            "password", PWD), admin);
        String coord = api.login(email, PWD);
        assertThat(api.get("/api/v1/rates?party=CLIENTE", coord).status()).isEqualTo(403);
        assertThat(api.get("/api/v1/settlements", coord).status()).isEqualTo(403);
    }

    // ------------------------------------------------------------------ utilidades

    record Home(String clientId, String recipientId) {
    }

    private void at(String hhmm) {
        clock.set(ZonedDateTime.of(DAY, LocalTime.parse(hhmm), BusinessTime.ZONE).toInstant());
    }

    private Res createSettlement(String party, String partyId, int expected) {
        Res r = api.post("/api/v1/settlements", Map.of("party", party, "partyId", partyId, "from", DAY.toString(),
            "to", DAY.toString()), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(expected);
        return r;
    }

    private void hours(String serviceId, String from, String to, Integer serviceKm) {
        Map<String, Object> body = new HashMap<>(Map.of("date", DAY.toString(), "startTime", from, "endTime", to,
            "reason", "Parte en papel"));
        if (serviceKm != null) {
            body.put("serviceKm", serviceKm);
        }
        Res r = api.put("/api/v1/services/" + serviceId + "/execution", body, admin);
        assertThat(r.status()).as(r.body()).isEqualTo(200);
    }

    private String assigned(Home h, String from, String to, String workerId) {
        Res r = api.post("/api/v1/services", Map.of("careRecipientId", h.recipientId, "serviceTypeId", typeId,
            "date", DAY.toString(), "startTime", from, "endTime", to), admin);
        assertThat(r.status()).as(r.body()).isEqualTo(201);
        String id = r.text("id");
        Res assign = api.post("/api/v1/services/" + id + "/assign", Map.of("workerId", workerId), admin);
        assertThat(assign.status()).as(assign.body()).isEqualTo(200);
        return id;
    }

    private Home home(String client, String address) {
        String clientId = api.post("/api/v1/clients", Map.of("fullName", client + " " + UUID.randomUUID()
            .toString().substring(0, 4)), admin).text("id");
        String recipientId = api.post("/api/v1/clients/" + clientId + "/recipients", Map.of("fullName",
            "Persona " + client, "address", address, "postalCode", "28004", "city", "Madrid"), admin)
            .node().get("recipients").get(0).get("id").asString();
        return new Home(clientId, recipientId);
    }

    private String worker(String name) {
        int n = (int) (Math.random() * 90_000_000) + 10_000_000;
        String dni = n + String.valueOf("TRWAGMYFPDXBNJZSQVHLCKE".charAt(n % 23));
        return api.post("/api/v1/workers", Map.of("fullName", "Prueba " + name + " " + n, "taxId", dni), admin)
            .text("id");
    }
}
