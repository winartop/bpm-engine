package com.bpmengine.controller;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.bpmengine.config.CorrelationIdFilter;
import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.dto.application.response.ApplicationCreatedResponse;
import com.bpmengine.dto.common.response.PageResponse;
import com.bpmengine.service.ApplicationService;
import com.bpmengine.service.IdempotencyService;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@WebMvcTest(ApplicationController.class)
@Import(CorrelationIdFilter.class)
class ApplicationControllerTest {

  private static final String KEY_HEADER = "X-Idempotency-Key";
  private static final String NIK = "3171000000000001";

  @Autowired
  MockMvc mvc;

  @MockitoBean
  IdempotencyService idempotency;

  @MockitoBean
  ApplicationService applications;

  private static String body(String name, String nik, String amount, String tenor) {
    return "{\"applicantName\":\"%s\",\"nationalId\":\"%s\",\"loanAmount\":%s,\"tenorMonths\":%s}".formatted(
        name,
        nik,
        amount,
        tenor
      );
  }

  private ResultActions submit(String key, String body) throws Exception {
    var request = post("/api/v1/applications").contentType(MediaType.APPLICATION_JSON).content(body);
    return mvc.perform(key == null ? request : request.header(KEY_HEADER, key));
  }

  private ResultActions expectFieldError(ResultActions result, String field) throws Exception {
    verifyNoInteractions(idempotency);
    return result
      .andExpect(status().isBadRequest())
      .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
      .andExpect(jsonPath("$.type").value("urn:problem:bpm-engine:validation-error"))
      .andExpect(jsonPath("$.errors[*].field").value(hasItem(field)));
  }

  @Test
  void validRequestIs202() throws Exception {
    UUID id = UUID.randomUUID();
    when(
      idempotency.execute(
        any(),
        eq("/api/v1/applications"),
        any(),
        eq(ApplicationCreatedResponse.class),
        anyInt(),
        any()
      )
    ).thenReturn(
      new IdempotencyService.Result<>(
        202,
        new ApplicationCreatedResponse(
          id,
          "APP-20261214-0001",
          "pi-1",
          ApplicationStatus.SUBMITTED,
          Instant.parse("2026-12-15T08:00:00Z")
        )
      )
    );

    submit(UUID.randomUUID().toString(), body("Jane Doe", NIK, "25000000", "24"))
      .andExpect(status().isAccepted())
      .andExpect(header().exists(CorrelationIdFilter.HEADER))
      .andExpect(jsonPath("$.applicationId").value(id.toString()))
      .andExpect(jsonPath("$.applicationNumber").value("APP-20261214-0001"))
      .andExpect(jsonPath("$.processInstanceId").value("pi-1"))
      .andExpect(jsonPath("$.status").value("SUBMITTED"))
      .andExpect(jsonPath("$.slaDeadline").value("2026-12-15T08:00:00Z"));
  }

  @Test
  void missingKeyIs400() throws Exception {
    expectFieldError(submit(null, body("Jane Doe", NIK, "25000000", "24")), KEY_HEADER);
  }

  @Test
  void malformedKeyIs400() throws Exception {
    expectFieldError(submit("not-a-uuid", body("Jane Doe", NIK, "25000000", "24")), KEY_HEADER);
  }

  @ParameterizedTest
  @CsvSource(
    delimiter = '|',
    value = {
      "'   '    | 3171000000000001 | 25000000      | 24   | applicantName",
      "ab       | 3171000000000001 | 25000000      | 24   | applicantName",
      "Jane Doe | 317100000000001  | 25000000      | 24   | nationalId",
      "Jane Doe | 3171000000000001 | 0             | 24   | loanAmount",
      "Jane Doe | 3171000000000001 | 1.005         | 24   | loanAmount",
      "Jane Doe | 3171000000000001 | 1000000000000 | 24   | loanAmount",
      "Jane Doe | 3171000000000001 | 25000000      | 5    | tenorMonths",
      "Jane Doe | 3171000000000001 | 25000000      | 61   | tenorMonths",
      "Jane Doe | 3171000000000001 | 25000000      | null | tenorMonths",
      "Jane Doe | 3171000000000001 | 25000000      | 12.5 | tenorMonths",
      "Jane Doe | 3171000000000001 | 25000000      | \"abc\" | tenorMonths",
      "Jane Doe | 3171000000000001 | 25000000      | 99999999999 | tenorMonths",
    }
  )
  void invalidFieldIs400(String name, String nik, String amount, String tenor, String field) throws Exception {
    expectFieldError(submit(UUID.randomUUID().toString(), body(name, nik, amount, tenor)), field).andExpect(
      content().string(not(containsString(nik)))
    );
  }

  @Test
  void listDefaultsToFirstPageOfTwentyWithoutFilters() throws Exception {
    when(applications.list(null, null, 0, 20)).thenReturn(new PageResponse<>(List.of(), 0, 20, 0, 0));

    mvc.perform(get("/api/v1/applications")).andExpect(status().isOk()).andExpect(jsonPath("$.size").value(20));
    verify(applications).list(null, null, 0, 20);
  }

  @ParameterizedTest
  @CsvSource({ "page,-1", "page,1000001", "size,0", "size,101", "status,NOPE", "isSlaBreached,maybe" })
  void invalidListParameterIs400(String name, String value) throws Exception {
    mvc
      .perform(get("/api/v1/applications").param(name, value))
      .andExpect(status().isBadRequest())
      .andExpect(jsonPath("$.type").value("urn:problem:bpm-engine:validation-error"))
      .andExpect(jsonPath("$.errors[0].field").value(name));
    verifyNoInteractions(applications);
  }
}
