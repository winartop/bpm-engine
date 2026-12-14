package com.bpmengine.service;

import com.bpmengine.config.CorrelationIdFilter;
import com.bpmengine.constant.TriggeredBy;
import com.bpmengine.dto.ApplicationCreatedResponse;
import com.bpmengine.dto.CreateApplicationRequest;
import com.bpmengine.entity.Application;
import com.bpmengine.entity.ApplicationAuditLog;
import com.bpmengine.repository.ApplicationRepository;
import com.bpmengine.repository.AuditLogRepository;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import org.camunda.bpm.engine.RuntimeService;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ApplicationService {

    private static final String PROCESS_KEY = "loan-approval";

    private final ApplicationRepository applications;
    private final AuditLogRepository auditLogs;
    private final RuntimeService runtime;
    private final Duration slaDuration;

    public ApplicationService(ApplicationRepository applications, AuditLogRepository auditLogs,
                              RuntimeService runtime, @Value("${bpm.sla.duration}") Duration slaDuration) {
        this.applications = applications;
        this.auditLogs = auditLogs;
        this.runtime = runtime;
        this.slaDuration = slaDuration;
    }

    /** Must run inside the idempotency transaction, so application, process, outbox and audit are atomic. */
    @Transactional(propagation = Propagation.MANDATORY)
    public ApplicationCreatedResponse submit(CreateApplicationRequest request) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS); // timestamptz precision
        String number = "APP-%s-%04d".formatted(
                DateTimeFormatter.BASIC_ISO_DATE.format(now.atOffset(ZoneOffset.UTC).toLocalDate()),
                applications.nextApplicationNumber());
        Application application = applications.save(Application.submit(number, request.applicantName(),
                request.nationalId(), request.loanAmount(), request.tenorMonths(), now.plus(slaDuration)));

        String id = application.getId().toString();
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        String processInstanceId = runtime.startProcessInstanceByKey(PROCESS_KEY, id,
                        Map.of("applicationId", id, "correlationId", correlationId,
                                "actor", TriggeredBy.BPM_ENGINE.name()))
                .getId();
        application.assignProcessInstance(processInstanceId);

        auditLogs.save(ApplicationAuditLog.record(application.getId(), null, application.getStatus(),
                TriggeredBy.API_GATEWAY, correlationId, "Application submitted"));
        return new ApplicationCreatedResponse(application.getId(), number, processInstanceId,
                application.getStatus(), application.getSlaDeadline());
    }
}
