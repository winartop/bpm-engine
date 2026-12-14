package com.bpmengine.activity;

import com.bpmengine.constant.EventType;
import com.bpmengine.entity.Application;
import com.bpmengine.entity.OutboxEvent;
import com.bpmengine.exception.ApplicationNotFoundException;
import com.bpmengine.repository.ApplicationRepository;
import com.bpmengine.repository.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.springframework.stereotype.Component;

/** Requests scoring by writing to the outbox, inside the transaction that runs this service task. */
@Component("triggerCreditScoringDelegate")
public class TriggerCreditScoringDelegate implements JavaDelegate {

    record ScoringPayload(UUID applicationId, String applicationNumber, String processInstanceId, int retryCount,
                          String correlationId) {
    }

    private final ApplicationRepository applications;
    private final OutboxEventRepository outbox;
    private final ObjectMapper json;

    public TriggerCreditScoringDelegate(ApplicationRepository applications, OutboxEventRepository outbox,
                                        ObjectMapper json) {
        this.applications = applications;
        this.outbox = outbox;
        this.json = json;
    }

    @Override
    public void execute(DelegateExecution execution) throws JsonProcessingException {
        UUID applicationId = UUID.fromString((String) execution.getVariable("applicationId"));
        Application application = applications.findById(applicationId)
                .orElseThrow(() -> new ApplicationNotFoundException(applicationId));
        // The entity does not know its process instance yet: the start call has not returned.
        ScoringPayload payload = new ScoringPayload(applicationId, application.getApplicationNumber(),
                execution.getProcessInstanceId(), application.getRetryCount(),
                (String) execution.getVariable("correlationId"));
        outbox.save(OutboxEvent.pending(applicationId, EventType.SCORING_REQUESTED,
                json.writeValueAsString(payload)));
    }
}
