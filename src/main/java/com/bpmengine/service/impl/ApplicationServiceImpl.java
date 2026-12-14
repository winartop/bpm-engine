package com.bpmengine.service.impl;

import com.bpmengine.config.CorrelationIdFilter;
import com.bpmengine.constant.ApplicationStatus;
import com.bpmengine.constant.TriggeredBy;
import com.bpmengine.dto.application.request.CreateApplicationRequest;
import com.bpmengine.dto.application.response.ApplicationCreatedResponse;
import com.bpmengine.dto.application.response.ApplicationResponse;
import com.bpmengine.dto.application.response.AuditLogResponse;
import com.bpmengine.dto.common.response.PageResponse;
import com.bpmengine.entity.Application;
import com.bpmengine.entity.ApplicationAuditLog;
import com.bpmengine.exception.ApplicationNotFoundException;
import com.bpmengine.mapper.ApplicationMapper;
import com.bpmengine.repository.ApplicationRepository;
import com.bpmengine.repository.AuditLogRepository;
import com.bpmengine.service.ApplicationService;
import com.bpmengine.specification.ApplicationSpecification;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.runtime.ActivityInstance;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class ApplicationServiceImpl implements ApplicationService {

  private static final String PROCESS_KEY = "loan-approval";

  private final ApplicationRepository applications;
  private final AuditLogRepository auditLogs;
  private final RuntimeService runtime;
  private final ApplicationMapper mapper;

  @Value("${bpm.sla.duration}")
  private final Duration slaDuration;

  @Override
  @Transactional(propagation = Propagation.MANDATORY)
  public ApplicationCreatedResponse submit(CreateApplicationRequest request) {
    Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS); // timestamptz precision
    String number =
      "APP-%s-%04d".formatted(
          DateTimeFormatter.BASIC_ISO_DATE.format(now.atOffset(ZoneOffset.UTC).toLocalDate()),
          applications.nextApplicationNumber()
        );
    Application application = applications.save(
      Application.submit(
        number,
        request.applicantName(),
        request.nationalId(),
        request.loanAmount(),
        request.tenorMonths(),
        now.plus(slaDuration)
      )
    );

    String id = application.getId().toString();
    String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
    String processInstanceId = runtime
      .startProcessInstanceByKey(
        PROCESS_KEY,
        id,
        Map.of("applicationId", id, "correlationId", correlationId, "actor", TriggeredBy.BPM_ENGINE.name())
      )
      .getId();
    application.assignProcessInstance(processInstanceId);

    auditLogs.save(
      ApplicationAuditLog.record(
        application.getId(),
        null,
        application.getStatus(),
        TriggeredBy.API_GATEWAY,
        correlationId,
        "Application submitted"
      )
    );
    return mapper.toCreatedResponse(application);
  }

  @Override
  @Transactional(readOnly = true)
  public ApplicationResponse find(UUID applicationId) {
    Application application = applications
      .findById(applicationId)
      .orElseThrow(() -> new ApplicationNotFoundException(applicationId));
    List<AuditLogResponse> trail = auditLogs
      .findByApplicationIdOrderByCreatedAtAscIdAsc(applicationId)
      .stream()
      .map(mapper::toAuditLogResponse)
      .toList();
    return mapper.toResponse(application, currentActivityId(application), trail);
  }

  @Override
  @Transactional(readOnly = true)
  public PageResponse<ApplicationResponse> list(ApplicationStatus status, Boolean slaBreached, int page, int size) {
    var result = applications.findAll(
      ApplicationSpecification.matches(status, slaBreached),
      PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"))
    );
    return new PageResponse<>(
      result.stream().map(a -> mapper.toResponse(a, currentActivityId(a), null)).toList(),
      page,
      size,
      result.getTotalElements(),
      result.getTotalPages()
    );
  }

  private String currentActivityId(Application application) {
    ApplicationStatus status = application.getStatus();
    if (status == ApplicationStatus.APPROVED || status == ApplicationStatus.REJECTED) {
      return null;
    }
    // shortcut: one engine lookup per row (max 100 per page); batch it if listing gets slow
    ActivityInstance instance = runtime.getActivityInstance(application.getProcessInstanceId());
    return instance == null ? null : instance.getChildActivityInstances()[0].getActivityId();
  }
}
