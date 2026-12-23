package io.vanillabp.camunda7.it;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * Counts the messages which went out, and answers the gateway of
 * <code>MessageEventProcess</code>. No transaction can take back a message which was sent, and
 * none takes back this counter.
 * <p>
 * It is also a delegate. <code>MessageEventBeanProcess</code> names it at its event instead of a
 * <code>&#64;WorkflowTask</code> method.
 */
@Component
@Profile({
    "message-event", "message-event-bean"
})
public class InformedCustomers implements JavaDelegate {

  private final AtomicInteger messagesSent = new AtomicInteger();

  private final AtomicInteger connectionsTried = new AtomicInteger();

  private final AtomicInteger goodbyesTried = new AtomicInteger();

  private final AtomicBoolean asked = new AtomicBoolean();

  @Override
  public void execute(
      final DelegateExecution execution) {

    send();

  }

  public void send() {

    messagesSent.incrementAndGet();

  }

  public int messagesSent() {

    return messagesSent.get();

  }

  /**
   * Fails the first time, like a mail server which is down for a moment.
   */
  public void connect() {

    if (connectionsTried.incrementAndGet() == 1) {
      throw new IllegalStateException("fails once, on purpose");
    }

  }

  public int connectionsTried() {

    return connectionsTried.get();

  }

  /**
   * Fails the first time as well, so the last message has a failure of its own.
   */
  public void sayGoodbye() {

    if (goodbyesTried.incrementAndGet() == 1) {
      throw new IllegalStateException("fails once, on purpose");
    }

  }

  public int goodbyesTried() {

    return goodbyesTried.get();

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
