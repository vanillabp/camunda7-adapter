package io.vanillabp.camunda7.it;

import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.ExecutionListener;

/**
 * Fails the engine job of the repeated-delivery scenario AFTER the
 * <code>&#64;WorkflowTask</code> method ran. It throws from the end listener of the task.
 * The engine rolls its job back and hands the same job out again. That is the redelivery
 * the test is about. Whatever the handler committed in a transaction of its own survives
 * that rollback. Whatever rode on the transaction of the engine does not.
 * <p>
 * The model names it by its class, so the engine makes it and no Spring bean is involved.
 */
public class FailTheJobOnce implements ExecutionListener {

  @Override
  public void notify(
      final DelegateExecution execution) {

    if (RepeatedDeliveryProbe.thisJobIsTheOneToFail()) {
      throw new IllegalStateException("failing the job of '%s' on purpose".formatted(execution.getCurrentActivityId()));
    }

  }

}
