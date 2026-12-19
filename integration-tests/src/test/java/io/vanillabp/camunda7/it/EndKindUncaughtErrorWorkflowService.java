package io.vanillabp.camunda7.it;

import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.TaskException;
import io.vanillabp.spi.service.WorkflowEnd;
import io.vanillabp.spi.service.WorkflowEnded;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * A workflow whose only task raises a BPMN error which no boundary event catches. It exists to
 * record what this engine makes of that end.
 */
@Service
@WorkflowService(
    workflowAggregateClass = EndKindUncaughtErrorAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "EndKindUncaughtErrorProcess"))
public class EndKindUncaughtErrorWorkflowService {

  /** The error code. The model has no boundary event for it, nor for any other code. */
  static final String ERROR_CODE = "NobodyCatchesThis";

  private final ProcessService<EndKindUncaughtErrorAggregate> processService;

  public EndKindUncaughtErrorWorkflowService(
      final ProcessService<EndKindUncaughtErrorAggregate> processService) {

    this.processService = processService;

  }

  public EndKindUncaughtErrorAggregate startWorkflow() {

    return processService.startWorkflow(new EndKindUncaughtErrorAggregate());

  }

  @WorkflowTask(taskDefinition = "throwAnErrorNobodyCatches")
  public void throwAnErrorNobodyCatches(
      final EndKindUncaughtErrorAggregate aggregate) throws TaskException {

    // the task is asynchronous, so the error is raised in a job of the engine and not in the
    // transaction which started the workflow
    throw new TaskException(ERROR_CODE);

  }

  @WorkflowEnded
  public void workflowEnded(
      final EndKindUncaughtErrorAggregate aggregate,
      final WorkflowEnd end) {

    aggregate.setEndedAs("%s/%s".formatted(end.kind(), end.endEventId()));

  }

}
