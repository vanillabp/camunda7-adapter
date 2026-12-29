package io.vanillabp.camunda7.it;

import java.util.concurrent.atomic.AtomicInteger;

import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.ExecutionListener;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * The Spring bean which version 1 of <code>BeanExpressionProcess</code> names. It counts how often
 * the engine reached it.
 */
@Component("visitorsBook")
@Profile("bean-expression")
public class VisitorsBook implements ExecutionListener {

  private final AtomicInteger visits = new AtomicInteger();

  @Override
  public void notify(
      final DelegateExecution execution) {

    visits.incrementAndGet();

  }

  /** What the input mapping reads. */
  public int page() {

    return visits.incrementAndGet();

  }

  /** What the condition reads. */
  public boolean open() {

    visits.incrementAndGet();
    return true;

  }

  public int visits() {

    return visits.get();

  }

}
