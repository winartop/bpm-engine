package com.bpmengine.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.bpmengine.config.CorrelationIdFilter;
import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.constant.TriggeredBy;
import com.bpmengine.dto.application.request.CreateApplicationRequest;
import com.bpmengine.dto.application.response.ApplicationCreatedResponse;
import com.bpmengine.entity.Application;
import com.bpmengine.entity.ApplicationAuditLog;
import com.bpmengine.exception.ApplicationNotFoundException;
import com.bpmengine.mapper.ApplicationMapperImpl;
import com.bpmengine.repository.ApplicationRepository;
import com.bpmengine.repository.AuditLogRepository;
import com.bpmengine.service.ApplicationService;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.runtime.ActivityInstance;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.slf4j.MDC;

class ApplicationServiceImplTest {

  private final ApplicationRepository applications = mock(ApplicationRepository.class);
  private final AuditLogRepository auditLogs = mock(AuditLogRepository.class);
  private final RuntimeService runtime = mock(RuntimeService.class);
  private final ApplicationService service = new ApplicationServiceImpl(
    applications,
    auditLogs,
    runtime,
    new ApplicationMapperImpl(),
    Duration.ofHours(24)
  );

  @AfterEach
  void clearMdc() {
    MDC.clear();
  }

  @Test
  @SuppressWarnings("unchecked")
  void submitStartsProcessAndWritesAudit() {
    MDC.put(CorrelationIdFilter.MDC_KEY, "trace-1");
    when(applications.nextApplicationNumber()).thenReturn(7L);
    when(applications.save(any())).thenAnswer(call -> call.getArgument(0));
    ProcessInstance instance = mock(ProcessInstance.class);
    when(instance.getId()).thenReturn("pi-1");
    when(runtime.startProcessInstanceByKey(anyString(), anyString(), anyMap())).thenReturn(instance);

    ApplicationCreatedResponse response = service.submit(
      new CreateApplicationRequest("Jane Doe", "3171000000000001", new BigDecimal("25000000"), 24)
    );

    String today = LocalDate.now(ZoneOffset.UTC).format(DateTimeFormatter.BASIC_ISO_DATE);
    assertThat(response.applicationNumber()).isEqualTo("APP-" + today + "-0007");
    assertThat(response.status()).isEqualTo(ApplicationStatus.SUBMITTED);
    assertThat(response.processInstanceId()).isEqualTo("pi-1");
    assertThat(response.slaDeadline()).isCloseTo(
      Instant.now().plus(24, ChronoUnit.HOURS),
      within(5, ChronoUnit.SECONDS)
    );

    ArgumentCaptor<Application> app = ArgumentCaptor.forClass(Application.class);
    verify(applications).save(app.capture());
    assertThat(app.getValue().getProcessInstanceId()).isEqualTo("pi-1");
    String id = response.applicationId().toString();
    verify(runtime).startProcessInstanceByKey(
      eq("loan-approval"),
      eq(id),
      eq(Map.<String, Object>of("applicationId", id, "correlationId", "trace-1", "actor", "BPM_ENGINE"))
    );

    ArgumentCaptor<ApplicationAuditLog> audit = ArgumentCaptor.forClass(ApplicationAuditLog.class);
    verify(auditLogs).save(audit.capture());
    assertThat(audit.getValue().getPreviousStatus()).isNull();
    assertThat(audit.getValue().getNewStatus()).isEqualTo(ApplicationStatus.SUBMITTED);
    assertThat(audit.getValue().getTriggeredBy()).isEqualTo(TriggeredBy.API_GATEWAY);
    assertThat(audit.getValue().getCorrelationId()).isEqualTo("trace-1");
    assertThat(audit.getValue().getRemarks()).isEqualTo("Application submitted");
  }

  private Application stored(ApplicationStatus... path) {
    Application application = Application.submit(
      "APP-20261214-0001",
      "Jane Doe",
      "3171000000000001",
      new BigDecimal("25000000"),
      24,
      Instant.parse("2026-12-15T08:00:00Z")
    );
    application.assignProcessInstance("pi-1");
    for (ApplicationStatus status : path) {
      application.transitionTo(status);
    }
    when(applications.findById(application.getId())).thenReturn(Optional.of(application));
    return application;
  }

  @Test
  void findReturnsCurrentActivityMaskedNationalIdAndAuditTrail() {
    Application application = stored();
    ActivityInstance child = mock(ActivityInstance.class);
    when(child.getActivityId()).thenReturn("WaitScoringResult");
    ActivityInstance root = mock(ActivityInstance.class);
    when(root.getChildActivityInstances()).thenReturn(new ActivityInstance[] { child });
    when(runtime.getActivityInstance("pi-1")).thenReturn(root);
    when(auditLogs.findByApplicationIdOrderByCreatedAtAscIdAsc(application.getId())).thenReturn(
      List.of(
        ApplicationAuditLog.record(
          application.getId(),
          null,
          ApplicationStatus.SUBMITTED,
          TriggeredBy.API_GATEWAY,
          "trace-1",
          "Application submitted"
        )
      )
    );

    var detail = service.find(application.getId());

    assertThat(detail.currentActivityId()).isEqualTo("WaitScoringResult");
    assertThat(detail.nationalId()).isEqualTo("3171********0001");
    assertThat(detail.auditLogs())
      .singleElement()
      .satisfies(log -> assertThat(log.triggeredBy()).isEqualTo(TriggeredBy.API_GATEWAY));
  }

  @Test
  void findReturnsNullActivityWhenInstanceIsGone() {
    assertThat(service.find(stored().getId()).currentActivityId()).isNull();
  }

  @ParameterizedTest
  @EnumSource(value = ApplicationStatus.class, names = { "APPROVED", "REJECTED" })
  void findDoesNotAskTheEngineForFinalStatus(ApplicationStatus status) {
    Application application = stored(ApplicationStatus.SCORING, status);

    assertThat(service.find(application.getId()).currentActivityId()).isNull();
    verifyNoInteractions(runtime);
  }

  @Test
  void findUnknownIdThrows() {
    assertThatThrownBy(() -> service.find(UUID.randomUUID())).isInstanceOf(ApplicationNotFoundException.class);
  }
}
