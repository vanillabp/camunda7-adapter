package io.vanillabp.camunda7.it;

import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowEnd;
import io.vanillabp.spi.service.WorkflowEnded;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * A workflow whose call activity calls {@code CalledOwnChildProcess}. That process is the
 * process of a workflow service of its own, with an aggregate of its own. So it is not
 * declared here as a secondary process, and it is no called process in the sense of
 * VanillaBP. The call activity hands one variable to it.
 */
@Service
@WorkflowService(
    workflowAggregateClass = CalledOwnCallerAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "CalledOwnCallerProcess"))
public class CalledOwnCallerWorkflowService {

  private final ProcessService<CalledOwnCallerAggregate> processService;

  public CalledOwnCallerWorkflowService(
      final ProcessService<CalledOwnCallerAggregate> processService) {

    this.processService = processService;

  }

  /**
   * Starts the workflow.
   *
   * @param childWaitsFor How long the called process waits at its timer, as an ISO duration
   * @return The workflow aggregate
   */
  public CalledOwnCallerAggregate startWorkflow(
      final String childWaitsFor) {

    final var aggregate = new CalledOwnCallerAggregate();
    aggregate.setChildWaitsFor(childWaitsFor);
    return processService.startWorkflow(aggregate);

  }

  @WorkflowTask(taskDefinition = "recordCalledOwnCallerWork")
  public void recordCalledOwnCallerWork(
      final CalledOwnCallerAggregate aggregate) {

    aggregate.setWorked(true);

  }

  @WorkflowEnded
  public void workflowEnded(
      final CalledOwnCallerAggregate aggregate,
      final WorkflowEnd end) {

    aggregate.setEndedAs("%s/%s".formatted(end.kind(), end.endEventId()));
    aggregate.setEndsHeard(aggregate.getEndsHeard() + 1);

  }

}
