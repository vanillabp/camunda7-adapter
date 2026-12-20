package io.vanillabp.camunda7.it;

import java.util.UUID;

import org.springframework.stereotype.Service;

import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.BpmsStartTrigger;
import io.vanillabp.spi.service.WorkflowEnd;
import io.vanillabp.spi.service.WorkflowEnded;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowStartedByBpms;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * The workflow service of the process which a call activity calls, while it has an aggregate
 * of its own. The application never starts it. Only a call activity does, so the engine
 * starts it, and this service names it in its <code>&#64;WorkflowStartedByBpms</code>
 * method.
 */
@Service
@WorkflowService(
    workflowAggregateClass = CalledOwnChildAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "CalledOwnChildProcess"))
public class CalledOwnChildWorkflowService {

  /**
   * Builds a NEW aggregate. It knows nothing about the workflow which called it, and it must
   * not need to.
   *
   * @param trigger Which start event fired
   * @return The new workflow aggregate
   */
  @WorkflowStartedByBpms
  public CalledOwnChildAggregate nameTheCalledWorkflow(
      final BpmsStartTrigger trigger) {

    final var aggregate = new CalledOwnChildAggregate();
    aggregate.setId("called-own-"
        + UUID.randomUUID());
    aggregate.setStartedAt(trigger.startEventId());
    return aggregate;

  }

  @WorkflowTask(taskDefinition = "recordCalledOwnChildWork")
  public void recordCalledOwnChildWork(
      final CalledOwnChildAggregate aggregate) {

    aggregate.setWorked(true);

  }

  @WorkflowEnded
  public void workflowEnded(
      final CalledOwnChildAggregate aggregate,
      final WorkflowEnd end) {

    aggregate.setEndedAs("%s/%s".formatted(end.kind(), end.endEventId()));
    aggregate.setEndsHeard(aggregate.getEndsHeard() + 1);

  }

}
