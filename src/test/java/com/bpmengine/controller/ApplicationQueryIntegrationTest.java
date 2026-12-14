package com.bpmengine.controller;

import static org.assertj.core.api.Assertions.assertThat;

import com.bpmengine.TestcontainersConfiguration;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.camunda.bpm.engine.RuntimeService;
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

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestcontainersConfiguration.class)
class ApplicationQueryIntegrationTest {

  @Autowired
  TestRestTemplate http;

  @Autowired
  JdbcTemplate jdbc;

  @Autowired
  RuntimeService runtime;

  @Autowired
  ObjectMapper json;

  @BeforeEach
  void cleanDatabase() {
    runtime
      .createProcessInstanceQuery()
      .list()
      .forEach(pi -> runtime.deleteProcessInstance(pi.getId(), "test cleanup"));
    jdbc.execute("truncate applications, application_audit_logs, outbox_events, idempotency_keys cascade");
  }

  private String submit() throws Exception {
    HttpHeaders headers = new HttpHeaders();
    headers.setContentType(MediaType.APPLICATION_JSON);
    headers.set("X-Idempotency-Key", UUID.randomUUID().toString());
    String body =
      "{\"applicantName\":\"Jane Doe\",\"nationalId\":\"3171000000000001\"," +
      "\"loanAmount\":25000000,\"tenorMonths\":24}";
    String response = http.postForObject("/api/v1/applications", new HttpEntity<>(body, headers), String.class);
    return json.readTree(response).get("applicationId").asText();
  }

  private JsonNode get(String url) throws Exception {
    ResponseEntity<String> response = http.getForEntity(url, String.class);
    assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
    return json.readTree(response.getBody());
  }

  @Test
  void detailShowsActivityMaskedNationalIdAndAuditTrailOldestFirst() throws Exception {
    String id = submit();
    jdbc.update(
      """
      insert into application_audit_logs
        (id, application_id, previous_status, new_status, triggered_by, correlation_id, remarks, created_at)
      values (gen_random_uuid(), ?::uuid, 'SUBMITTED', 'SUBMITTED', 'SLA_WATCHDOG', 'c-2', 'later',
              now() + interval '1 hour')""",
      id
    );

    JsonNode detail = get("/api/v1/applications/" + id);

    assertThat(detail.get("applicationId").asText()).isEqualTo(id);
    assertThat(detail.get("currentActivityId").asText()).isEqualTo("WaitScoringResult");
    assertThat(detail.get("nationalId").asText()).isEqualTo("3171********0001");
    assertThat(detail.get("isSlaBreached").asBoolean()).isFalse();
    assertThat(detail.has("creditScore")).isTrue();
    assertThat(detail.get("auditLogs"))
      .extracting(log -> log.get("triggeredBy").asText())
      .containsExactly("API_GATEWAY", "SLA_WATCHDOG");
    assertThat(detail.get("auditLogs").get(0).get("previousStatus").isNull()).isTrue();
  }

  @Test
  void finishedProcessHasNullActivity() throws Exception {
    String id = submit();
    runtime.createProcessInstanceQuery().list().forEach(pi -> runtime.deleteProcessInstance(pi.getId(), "finished"));

    assertThat(get("/api/v1/applications/" + id).get("currentActivityId").isNull()).isTrue();
  }

  @Test
  void unknownIdIs404() {
    ResponseEntity<String> response = http.getForEntity("/api/v1/applications/" + UUID.randomUUID(), String.class);

    assertThat(response.getStatusCode().value()).isEqualTo(404);
    assertThat(response.getBody()).contains("urn:problem:bpm-engine:not-found");
  }

  @Test
  void listPagesNewestFirstAndFilters() throws Exception {
    String first = submit();
    String second = submit();
    String third = submit();
    jdbc.update("update applications set is_sla_breached = true where id = ?::uuid", first);
    jdbc.update("update applications set status = 'MANUAL_REVIEW' where id = ?::uuid", second);

    JsonNode page = get("/api/v1/applications?size=2");
    assertThat(page.get("content")).extracting(a -> a.get("applicationId").asText()).containsExactly(third, second);
    assertThat(page.get("content").get(0).has("auditLogs")).isFalse();
    assertThat(page.get("content").get(0).get("nationalId").asText()).isEqualTo("3171********0001");
    assertThat(page.get("page").asInt()).isZero();
    assertThat(page.get("size").asInt()).isEqualTo(2);
    assertThat(page.get("totalElements").asInt()).isEqualTo(3);
    assertThat(page.get("totalPages").asInt()).isEqualTo(2);

    assertThat(get("/api/v1/applications").get("size").asInt()).isEqualTo(20);
    assertThat(get("/api/v1/applications?status=MANUAL_REVIEW").get("content"))
      .extracting(a -> a.get("applicationId").asText())
      .containsExactly(second);
    assertThat(get("/api/v1/applications?isSlaBreached=true").get("content"))
      .extracting(a -> a.get("applicationId").asText())
      .containsExactly(first);
    assertThat(get("/api/v1/applications?isSlaBreached=false&status=SUBMITTED").get("content"))
      .extracting(a -> a.get("applicationId").asText())
      .containsExactly(third);
  }

  @Test
  void invalidParametersAre400WithFieldErrors() throws Exception {
    for (String[] invalid : new String[][] {
      { "page", "-1" },
      { "page", "2000000000" },
      { "size", "0" },
      { "size", "101" },
      { "status", "NOPE" },
      { "isSlaBreached", "maybe" },
    }) {
      ResponseEntity<String> response = http.getForEntity(
        "/api/v1/applications?" + invalid[0] + "=" + invalid[1],
        String.class
      );

      assertThat(response.getStatusCode().value()).as(invalid[0] + "=" + invalid[1]).isEqualTo(400);
      JsonNode problem = json.readTree(response.getBody());
      assertThat(problem.get("type").asText()).isEqualTo("urn:problem:bpm-engine:validation-error");
      assertThat(problem.get("errors").get(0).get("field").asText()).isEqualTo(invalid[0]);
    }
  }
}
