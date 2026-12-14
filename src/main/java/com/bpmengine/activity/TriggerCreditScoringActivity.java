package com.bpmengine.activity;

import com.bpmengine.constant.EventType;
import com.bpmengine.dto.scoring.ScoringPayload;
import com.bpmengine.entity.Application;
import com.bpmengine.entity.OutboxEvent;
import com.bpmengine.exception.ApplicationNotFoundException;
import com.bpmengine.repository.ApplicationRepository;
import com.bpmengine.repository.OutboxEventRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.springframework.stereotype.Component;

/** Requests scoring by writing to the outbox, inside the transaction that runs this service task. */
@Component
@RequiredArgsConstructor
public class TriggerCreditScoringActivity extends BaseActivity {

  private final ApplicationRepository applications;
  private final OutboxEventRepository outbox;
  private final ObjectMapper json;

  @Override
  protected void executeActivity(DelegateExecution execution) throws JsonProcessingException {
    UUID applicationId = UUID.fromString((String) execution.getVariable("applicationId"));
    Application application = applications
      .findById(applicationId)
      .orElseThrow(() -> new ApplicationNotFoundException(applicationId));
    // The entity does not know its process instance yet: the start call has not returned.
    ScoringPayload payload = new ScoringPayload(
      applicationId,
      application.getApplicationNumber(),
      execution.getProcessInstanceId(),
      application.getRetryCount(),
      (String) execution.getVariable("correlationId")
    );
    outbox.save(OutboxEvent.pending(applicationId, EventType.SCORING_REQUESTED, json.writeValueAsString(payload)));
  }
}
