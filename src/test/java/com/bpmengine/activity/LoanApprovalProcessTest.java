package com.bpmengine.activity;

import static org.camunda.bpm.engine.test.assertions.bpmn.BpmnAwareTests.assertThat;
import static org.camunda.bpm.engine.test.assertions.bpmn.BpmnAwareTests.runtimeService;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.camunda.bpm.engine.test.Deployment;
import org.camunda.bpm.engine.test.junit5.ProcessEngineExtension;
import org.camunda.bpm.engine.test.mock.MockExpressionManager;
import org.camunda.bpm.engine.test.mock.Mocks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;

/** Runs the real BPMN on an in-memory engine; only the delegate is a mock. */
class LoanApprovalProcessTest {

    @RegisterExtension
    static ProcessEngineExtension extension = ProcessEngineExtension.builder().useProcessEngine(engine()).build();

    private static ProcessEngine engine() {
        StandaloneInMemProcessEngineConfiguration configuration = new StandaloneInMemProcessEngineConfiguration();
        configuration.setExpressionManager(new MockExpressionManager());
        configuration.setEnforceHistoryTimeToLive(false);
        configuration.setJdbcUrl("jdbc:h2:mem:loan-approval-test;DB_CLOSE_DELAY=-1");
        return configuration.buildProcessEngine();
    }

    @AfterEach
    void resetMocks() {
        Mocks.reset();
    }

    @Test
    @Deployment(resources = "processes/loan-approval.bpmn")
    void startRunsScoringTriggerAndWaitsForResult() throws Exception {
        TriggerCreditScoringDelegate delegate = mock(TriggerCreditScoringDelegate.class);
        Mocks.register("triggerCreditScoringDelegate", delegate);

        ProcessInstance pi = runtimeService().startProcessInstanceByKey("loan-approval", "app-1");

        assertThat(pi).hasPassed("TriggerCreditScoring").isWaitingAt("WaitScoringResult");
        verify(delegate).execute(any());

        runtimeService().correlateMessage("ScoringResultReceived", "app-1");

        assertThat(pi).isEnded();
    }
}
