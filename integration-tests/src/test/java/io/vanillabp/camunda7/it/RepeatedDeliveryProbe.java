package io.vanillabp.camunda7.it;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.stereotype.Component;

/**
 * What the repeated-delivery scenario observes and steers. It counts how often the
 * <code>&#64;WorkflowTask</code> method was entered, and it says whether the next job is to
 * fail after the method ran. Both live outside the database on purpose. The rollback which
 * causes the redelivery would also take back a counter stored with the aggregate.
 */
@Component
public class RepeatedDeliveryProbe {

  private final AtomicInteger handlerInvocations = new AtomicInteger();

  /** Static, because the engine makes the listener which reads it, and not Spring. */
  private static final AtomicBoolean FAIL_THE_NEXT_JOB = new AtomicBoolean();

  public void reset() {

    handlerInvocations.set(0);
    FAIL_THE_NEXT_JOB.set(false);

  }

  public void countHandlerInvocation() {

    handlerInvocations.incrementAndGet();

  }

  public int handlerInvocations() {

    return handlerInvocations.get();

  }

  public void failTheNextJob() {

    FAIL_THE_NEXT_JOB.set(true);

  }

  /**
   * @return Whether this job is the one to fail, answered once
   */
  public static boolean thisJobIsTheOneToFail() {

    return FAIL_THE_NEXT_JOB.getAndSet(false);

  }

}
