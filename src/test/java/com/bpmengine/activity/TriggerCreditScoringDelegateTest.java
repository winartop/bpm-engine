package com.bpmengine.activity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.bpmengine.constant.EventType;
import com.bpmengine.constant.OutboxStatus;
import com.bpmengine.entity.Application;
import com.bpmengine.entity.OutboxEvent;
import com.bpmengine.repository.ApplicationRepository;
import com.bpmengine.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class TriggerCreditScoringDelegateTest {

    private final ApplicationRepository applications = mock(ApplicationRepository.class);
    private final OutboxEventRepository outbox = mock(OutboxEventRepository.class);
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void writesPendingScoringRequestedEvent() throws Exception {
        Application app = Application.submit("APP-20261214-0001", "Jane Doe", "3171000000000001",
                new BigDecimal("25000000"), 24, Instant.now());
        DelegateExecution execution = mock(DelegateExecution.class);
        when(execution.getVariable("applicationId")).thenReturn(app.getId().toString());
        when(execution.getVariable("correlationId")).thenReturn("trace-1");
        when(execution.getProcessInstanceId()).thenReturn("pi-1");
        when(applications.findById(app.getId())).thenReturn(Optional.of(app));

        new TriggerCreditScoringDelegate(applications, outbox, json).execute(execution);

        ArgumentCaptor<OutboxEvent> captor = ArgumentCaptor.forClass(OutboxEvent.class);
        verify(outbox).save(captor.capture());
        OutboxEvent event = captor.getValue();
        assertThat(event.getEventType()).isEqualTo(EventType.SCORING_REQUESTED);
        assertThat(event.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(event.getAggregateId()).isEqualTo(app.getId());
        assertThat(json.readTree(event.getPayload())).isEqualTo(json.readTree("""
                {"applicationId":"%s","applicationNumber":"APP-20261214-0001",
                 "processInstanceId":"pi-1","retryCount":0,"correlationId":"trace-1"}
                """.formatted(app.getId())));
    }
}
