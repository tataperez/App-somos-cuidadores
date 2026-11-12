package com.somoscuidadores.pv.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Prueba de integración contra un PostgreSQL real. Se omite si no hay Docker. */
@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
class FlywayMigrationIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void allMigrationsAreApplied() {
        Integer applied = jdbc.queryForObject(
            "select count(*) from flyway_schema_history where success", Integer.class);
        assertThat(applied).isGreaterThanOrEqualTo(2);
    }

    @Test
    void btreeGistExtensionIsInstalled() {
        Integer n = jdbc.queryForObject(
            "select count(*) from pg_extension where extname = 'btree_gist'", Integer.class);
        assertThat(n).isEqualTo(1);
    }

    @Test
    void auditLogIsAppendOnly() {
        jdbc.update("insert into audit_log(action, entity_type) values ('CREATE', 'it-test')");
        assertThatThrownBy(() -> jdbc.update("update audit_log set action = action"))
            .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("delete from audit_log"))
            .hasMessageContaining("append-only");
    }
}
