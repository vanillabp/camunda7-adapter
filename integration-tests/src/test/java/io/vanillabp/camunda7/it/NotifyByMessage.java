package io.vanillabp.camunda7.it;

import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;

/**
 * Sends the message of a throw event of the mixed process. The model names this class, so the same
 * model works on Quarkus, where the expressions of the engine see no beans.
 */
public class NotifyByMessage implements JavaDelegate {

  @Override
  public void execute(
      final DelegateExecution execution) {

    // nothing to send: the tests ask for the transaction boundaries of the event

  }

}
