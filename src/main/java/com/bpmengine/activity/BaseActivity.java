package com.bpmengine.activity;

import lombok.extern.slf4j.Slf4j;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;

/** Common entry point of every BPMN service task. */
@Slf4j
public abstract class BaseActivity implements JavaDelegate {

  @Override
  public final void execute(DelegateExecution execution) throws Exception {
    log.info("{} started, processInstanceId={}", getClass().getSimpleName(), execution.getProcessInstanceId());
    executeActivity(execution);
  }

  protected abstract void executeActivity(DelegateExecution execution) throws Exception;
}
