package com.bpmengine.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

import com.bpmengine.TestcontainersConfiguration;
import com.bpmengine.repository.AuditLogRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class SubmitApplicationIntegrationTest {

    @Autowired TestRestTemplate http;
    @Autowired JdbcTemplate jdbc;
    @Autowired RuntimeService runtime;
    @Autowired ObjectMapper json;
    @MockitoSpyBean AuditLogRepository auditLogs;

    @BeforeEach
    void cleanDatabase() {
        runtime.createProcessInstanceQuery().list().forEach(
                pi -> runtime.deleteProcessInstance(pi.getId(), "test cleanup"));
        jdbc.execute("truncate applications, application_audit_logs, outbox_events, idempotency_keys cascade");
    }

    private static String body(String amount) {
        return "{\"applicantName\":\"Jane Doe\",\"nationalId\":\"3171000000000001\",\"loanAmount\":" + amount
                + ",\"tenorMonths\":24}";
    }

    private ResponseEntity<String> submit(UUID key, String body) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("X-Idempotency-Key", key.toString());
        return http.postForEntity("/api/v1/applications", new HttpEntity<>(body, headers), String.class);
    }

    private int count(String table) {
        return jdbc.queryForObject("select count(*) from " + table, Integer.class);
    }

    private long instances() {
        return runtime.createProcessInstanceQuery().count();
    }

    private void assertNothingButOneSubmission() {
        assertThat(count("applications")).isEqualTo(1);
        assertThat(count("application_audit_logs")).isEqualTo(1);
        assertThat(count("outbox_events")).isEqualTo(1);
        assertThat(count("idempotency_keys")).isEqualTo(1);
        assertThat(instances()).isEqualTo(1);
    }

    @Test
    void submitPersistsEverythingOnce() throws Exception {
        ResponseEntity<String> response = submit(UUID.randomUUID(), body("25000000"));

        assertThat(response.getStatusCode().value()).isEqualTo(202);
        assertNothingButOneSubmission();
        JsonNode result = json.readTree(response.getBody());
        ProcessInstance instance = runtime.createProcessInstanceQuery()
                .processInstanceBusinessKey(result.get("applicationId").asText()).singleResult();
        assertThat(instance.getId()).isEqualTo(result.get("processInstanceId").asText());
        assertThat(runtime.getActiveActivityIds(instance.getId())).containsExactly("WaitScoringResult");
        assertThat(jdbc.queryForObject("select status from applications", String.class)).isEqualTo("SUBMITTED");
        assertThat(jdbc.queryForObject("select process_instance_id from applications", String.class))
                .isEqualTo(instance.getId());
        assertThat(jdbc.queryForObject("select status from outbox_events", String.class)).isEqualTo("PENDING");
    }

    @Test
    void replayReturnsIdenticalResponseEvenWithDifferentAmountFormatting() {
        UUID key = UUID.randomUUID();

        ResponseEntity<String> first = submit(key, body("25000000"));
        ResponseEntity<String> second = submit(key, body("25000000.00"));

        assertThat(second.getStatusCode()).isEqualTo(first.getStatusCode());
        assertThat(second.getBody()).isEqualTo(first.getBody());
        assertNothingButOneSubmission();
    }

    @Test
    void sameKeyDifferentBodyIs422() {
        UUID key = UUID.randomUUID();
        submit(key, body("25000000"));

        ResponseEntity<String> response = submit(key, body("99"));

        assertThat(response.getStatusCode().value()).isEqualTo(422);
        assertThat(response.getBody()).contains("urn:problem:bpm-engine:idempotency-key-reuse");
        assertNothingButOneSubmission();
    }

    @Test
    void parallelSameKeyCreatesOneApplication() throws Exception {
        try (ExecutorService pool = Executors.newFixedThreadPool(8)) {
            for (int round = 1; round <= 5; round++) {
                UUID key = UUID.randomUUID();
                CountDownLatch start = new CountDownLatch(1);
                List<Future<ResponseEntity<String>>> futures = new ArrayList<>();
                for (int i = 0; i < 8; i++) {
                    futures.add(pool.submit(() -> {
                        start.await();
                        return submit(key, body("25000000"));
                    }));
                }
                start.countDown();

                List<String> bodies = new ArrayList<>();
                for (Future<ResponseEntity<String>> future : futures) {
                    ResponseEntity<String> response = future.get();
                    assertThat(response.getStatusCode().value()).isEqualTo(202);
                    bodies.add(response.getBody());
                }
                assertThat(bodies).containsOnly(bodies.getFirst());
                assertThat(count("applications")).isEqualTo(round);
                assertThat(count("outbox_events")).isEqualTo(round);
                assertThat(instances()).isEqualTo(round);
            }
        }
    }

    @Test
    void failureRollsBackEverythingAndAllowsRetryWithSameKey() {
        UUID key = UUID.randomUUID();
        doThrow(new IllegalStateException("boom")).when(auditLogs).save(any());

        assertThat(submit(key, body("25000000")).getStatusCode().value()).isEqualTo(500);
        assertThat(count("applications")).isZero();
        assertThat(count("outbox_events")).isZero();
        assertThat(count("idempotency_keys")).isZero();
        assertThat(instances()).isZero();

        reset(auditLogs);
        assertThat(submit(key, body("25000000")).getStatusCode().value()).isEqualTo(202);
        assertNothingButOneSubmission();
    }
}
