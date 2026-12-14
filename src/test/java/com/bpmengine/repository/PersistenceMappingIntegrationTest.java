package com.bpmengine.repository;

import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.constant.EventType;
import com.bpmengine.constant.OutboxStatus;
import com.bpmengine.constant.TriggeredBy;
import com.bpmengine.entity.Application;
import com.bpmengine.entity.ApplicationAuditLog;
import com.bpmengine.entity.IdempotencyKey;
import com.bpmengine.entity.OutboxEvent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bpmengine.TestcontainersConfiguration;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Runs against the real Flyway schema (ddl-auto=validate) on PostgreSQL 16. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@Transactional(propagation = Propagation.NOT_SUPPORTED) // each step commits, like production code
class PersistenceMappingIntegrationTest {

    @Autowired ApplicationRepository applications;
    @Autowired AuditLogRepository auditLogs;
    @Autowired OutboxEventRepository outboxEvents;
    @Autowired IdempotencyKeyRepository idempotencyKeys;
    @Autowired JdbcTemplate jdbc;

    @Test
    void applicationRoundTripsAllColumns() {
        Instant sla = Instant.now().plus(1, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MICROS);
        Application app = Application.submit("APP-20261214-0101", "Jane Doe", "3171234567890001",
                new BigDecimal("25000000.50"), 24, sla);
        app.assignProcessInstance("pi-" + app.getId());
        applications.save(app);

        Application loaded = applications.findById(app.getId()).orElseThrow();

        assertThat(loaded.getApplicationNumber()).isEqualTo("APP-20261214-0101");
        assertThat(loaded.getNationalId()).isEqualTo("3171234567890001");
        assertThat(loaded.getLoanAmount()).isEqualByComparingTo("25000000.50");
        assertThat(loaded.getTenorMonths()).isEqualTo(24);
        assertThat(loaded.getStatus()).isEqualTo(ApplicationStatus.SUBMITTED);
        assertThat(loaded.getSlaDeadline()).isEqualTo(sla);
        assertThat(loaded.getVersion()).isZero();
        assertThat(loaded.getCreatedAt()).isNotNull();
        assertThat(loaded.getUpdatedAt()).isNotNull();
    }

    @Test
    void concurrentUpdateOfTheSameApplicationFailsWithOptimisticLock() {
        Application app = applications.save(newApplication("APP-20261214-0102"));

        Application workerCopy = applications.findById(app.getId()).orElseThrow();
        Application watchdogCopy = applications.findById(app.getId()).orElseThrow();

        workerCopy.transitionTo(ApplicationStatus.SCORING);
        applications.save(workerCopy);

        watchdogCopy.markSlaBreached();
        assertThatThrownBy(() -> applications.save(watchdogCopy))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);

        Application current = applications.findById(app.getId()).orElseThrow();
        assertThat(current.getStatus()).isEqualTo(ApplicationStatus.SCORING);
        assertThat(current.isSlaBreached()).isFalse();
        assertThat(current.getVersion()).isEqualTo(1);
    }

    @Test
    void auditLogIsStoredForTheApplication() {
        Application app = applications.save(newApplication("APP-20261214-0103"));

        auditLogs.save(ApplicationAuditLog.record(app.getId(), null, ApplicationStatus.SUBMITTED,
                TriggeredBy.API_GATEWAY, "cid-1", "Application submitted"));

        ApplicationAuditLog log = auditLogs.findAll().stream()
                .filter(l -> l.getApplicationId().equals(app.getId())).findFirst().orElseThrow();
        assertThat(log.getPreviousStatus()).isNull();
        assertThat(log.getNewStatus()).isEqualTo(ApplicationStatus.SUBMITTED);
        assertThat(log.getTriggeredBy()).isEqualTo(TriggeredBy.API_GATEWAY);
        assertThat(log.getCreatedAt()).isNotNull();
    }

    @Test
    void outboxPayloadIsStoredAsJsonb() {
        Application app = applications.save(newApplication("APP-20261214-0104"));

        OutboxEvent event = outboxEvents.save(OutboxEvent.pending(app.getId(), EventType.SCORING_REQUESTED,
                "{\"applicationId\":\"" + app.getId() + "\",\"retryCount\":0}"));

        String type = jdbc.queryForObject("select jsonb_typeof(payload) from outbox_events where id = ?",
                String.class, event.getId());
        Integer retryCount = jdbc.queryForObject("select (payload->>'retryCount')::int from outbox_events where id = ?",
                Integer.class, event.getId());
        assertThat(type).isEqualTo("object");
        assertThat(retryCount).isZero();
        assertThat(outboxEvents.findById(event.getId()).orElseThrow().getStatus()).isEqualTo(OutboxStatus.PENDING);
    }

    @Test
    void idempotencyKeyUsesCompositeKeyOfKeyAndPath() {
        UUID key = UUID.randomUUID();
        String hash = "a".repeat(64);
        idempotencyKeys.save(IdempotencyKey.start(key, "/api/v1/applications", hash));
        idempotencyKeys.save(IdempotencyKey.start(key, "/api/v1/applications/x/retry", hash));

        assertThat(idempotencyKeys.findById(new IdempotencyKey.Id(key, "/api/v1/applications")))
                .get().extracting(IdempotencyKey::getRequestHash).isEqualTo(hash);
        assertThat(idempotencyKeys.count()).isGreaterThanOrEqualTo(2);
    }

    @Test
    void applicationNumberSequenceIsAvailable() {
        Long first = jdbc.queryForObject("select nextval('application_number_seq')", Long.class);
        Long second = jdbc.queryForObject("select nextval('application_number_seq')", Long.class);

        assertThat(second).isGreaterThan(first);
    }

    private static Application newApplication(String number) {
        return Application.submit(number, "Jane Doe", "3171234567890001", new BigDecimal("1000000"), 12,
                Instant.now().plus(1, ChronoUnit.DAYS));
    }
}
