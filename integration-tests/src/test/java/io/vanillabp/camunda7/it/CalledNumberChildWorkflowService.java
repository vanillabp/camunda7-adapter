package io.vanillabp.camunda7.it;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Service;

import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowStartedByBpms;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * The workflow service of the called process, which has an aggregate of its own.
 */
@Service
@WorkflowService(
    workflowAggregateClass = CalledNumberChildAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "CalledNumberChildProcess"))
public class CalledNumberChildWorkflowService {

  /** The first id this service gives. The ids of the callers in the test are far below. */
  static final long FIRST_ID = 1500000;

  private final AtomicLong ids = new AtomicLong(FIRST_ID);

  @WorkflowStartedByBpms
  public CalledNumberChildAggregate nameTheCalledWorkflow() {

    final var aggregate = new CalledNumberChildAggregate();
    aggregate.setId(ids.getAndIncrement());
    return aggregate;

  }

  @WorkflowTask
  public void recordCalledNumberChildWork(
      final CalledNumberChildAggregate aggregate) {

    aggregate.setWorked(true);

  }

}
