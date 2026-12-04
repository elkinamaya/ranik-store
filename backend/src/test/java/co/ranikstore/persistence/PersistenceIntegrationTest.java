package co.ranikstore.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.Arrays;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

class PersistenceIntegrationTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void persistsEnforcesConstraintsRollsBackAndDoesNotRepeatMigrationAfterRestart() {
        String jdbcUrl = "jdbc:sqlite:" + temporaryDirectory.resolve("persistence-test.db");

        try (ConfigurableApplicationContext firstRun = startApplication(jdbcUrl)) {
            SampleParentRepository parents = firstRun.getBean(SampleParentRepository.class);
            SampleRecordRepository records = firstRun.getBean(SampleRecordRepository.class);
            JdbcTemplate jdbc = firstRun.getBean(JdbcTemplate.class);

            assertThat(jdbc.queryForObject("PRAGMA foreign_keys", Integer.class)).isEqualTo(1);

            SampleParent parent = parents.saveAndFlush(new SampleParent("grupo-de-prueba"));
            SampleRecord saved = records.saveAndFlush(new SampleRecord(parent, "registro-visible", 7));

            assertThat(records.findByLabel("registro-visible"))
                    .get()
                    .extracting(SampleRecord::getQuantity)
                    .isEqualTo(7L);

            assertThatThrownBy(() -> jdbc.update(
                    "INSERT INTO sample_record(parent_id, label, quantity) VALUES (?, ?, ?)",
                    parent.getId(), "registro-visible", 1))
                    .isInstanceOf(RuntimeException.class);

            assertThatThrownBy(() -> jdbc.update(
                    "INSERT INTO sample_record(parent_id, label, quantity) VALUES (?, ?, ?)",
                    "id-de-padre-inexistente", "fk-invalida", 1))
                    .isInstanceOf(RuntimeException.class);

            assertThatThrownBy(() -> jdbc.update(
                    "INSERT INTO sample_record(parent_id, label, quantity) VALUES (?, ?, ?)",
                    parent.getId(), "cantidad-negativa", -1))
                    .isInstanceOf(RuntimeException.class);

            TransactionTemplate transaction = new TransactionTemplate(
                    firstRun.getBean(JpaTransactionManager.class));
            assertThatThrownBy(() -> transaction.execute(status -> {
                jdbc.update("INSERT INTO sample_parent(name) VALUES (?)", "debe-revertirse");
                throw new IllegalStateException("Fallo deliberado para probar rollback");
            })).isInstanceOf(IllegalStateException.class)
                    .hasMessage("Fallo deliberado para probar rollback");

            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sample_parent WHERE name = ?", Integer.class, "debe-revertirse"))
                    .isZero();

            assertThat(Arrays.stream(firstRun.getBean(Flyway.class).info().applied())
                    .map(info -> info.getVersion().getVersion())
                    .toList()).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
        }

        try (ConfigurableApplicationContext secondRun = startApplication(jdbcUrl)) {
            JdbcTemplate jdbc = secondRun.getBean(JdbcTemplate.class);
            SampleRecordRepository records = secondRun.getBean(SampleRecordRepository.class);

            assertThat(records.findByLabel("registro-visible")).isPresent();
            assertThat(jdbc.queryForObject(
                    "SELECT COUNT(*) FROM flyway_schema_history WHERE version = '1' AND success = 1",
                    Integer.class)).isEqualTo(1);
            assertThat(Arrays.stream(secondRun.getBean(Flyway.class).info().applied())
                    .map(info -> info.getVersion().getVersion())
                    .toList()).containsExactly("1", "2", "3", "4", "5", "6", "7", "8", "9", "10", "11", "12");
        }
    }

    private ConfigurableApplicationContext startApplication(String jdbcUrl) {
        return new SpringApplicationBuilder(PersistenceSpikeApplication.class)
                .web(WebApplicationType.NONE)
                .properties(
                        "spring.datasource.url=" + jdbcUrl,
                        "spring.datasource.driver-class-name=org.sqlite.JDBC",
                        "spring.datasource.username=",
                        "spring.datasource.password=",
                        "spring.jpa.hibernate.ddl-auto=validate",
                        "spring.datasource.hikari.maximum-pool-size=1",
                        "spring.main.banner-mode=off")
                .run();
    }
}
