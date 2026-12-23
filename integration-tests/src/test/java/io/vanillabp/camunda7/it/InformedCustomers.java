package io.vanillabp.camunda7.it;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Sends the message of <code>MessageEventProcess</code> and answers the gateway behind it. The
 * messages are only counted. No transaction can take back a message which was sent, and none takes
 * back this counter.
 */
@Component
@Profile("message-event")
public class InformedCustomers implements JavaDelegate {

  private final AtomicInteger messagesSent = new AtomicInteger();

  private final AtomicBoolean asked = new AtomicBoolean();

  @Override
  public void execute(
      final DelegateExecution execution) {

    messagesSent.incrementAndGet();

  }

  public int messagesSent() {

    return messagesSent.get();

  }

  /**
   * Read by the gateway behind the message. The first question fails, like a service which is
   * down for a moment.
   *
   * @return Always <code>true</code>, from the second question on
   */
  public boolean failTheFirstQuestion() {

    if (asked.compareAndSet(false, true)) {
      throw new IllegalStateException("fails once, on purpose");
    }
    return true;

  }

}
