package com.bpmengine;

import static org.assertj.core.api.Assertions.assertThat;

import org.camunda.bpm.engine.ProcessEngine;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@Import(TestcontainersConfiguration.class)
class ApplicationContextIntegrationTest {

    @Autowired Flyway flyway;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProcessEngine processEngine;
    @Autowired RabbitTemplate rabbitTemplate;

    @Test
    void flywayAppliesAllApplicationMigrations() {
        assertThat(flyway.info().applied())
                .extracting(m -> m.getVersion().getVersion())
                .containsExactly("1", "2", "3", "4");
        assertThat(flyway.info().pending()).isEmpty();
    }

    @Test
    void camundaEngineStartsAndOwnsItsTables() {
        assertThat(processEngine.getName()).isEqualTo("default");
        Integer camundaTables = jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_name like 'act\\_%'", Integer.class);
        assertThat(camundaTables).isPositive();
    }

    @Test
    void rabbitMqIsReachable() {
        Boolean open = rabbitTemplate.execute(channel -> channel.isOpen());
        assertThat(open).isTrue();
    }
}
