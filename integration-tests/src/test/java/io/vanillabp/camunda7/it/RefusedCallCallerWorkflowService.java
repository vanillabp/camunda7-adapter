package io.vanillabp.camunda7.it;

import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;

/**
 * A workflow which calls {@code CalledOwnChildProcess} right behind its start and hands it a
 * business key none of its aggregates has.
 */
@Service
@WorkflowService(
    workflowAggregateClass = RefusedCallCallerAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "RefusedCallCallerProcess"))
public class RefusedCallCallerWorkflowService {

  private final ProcessService<RefusedCallCallerAggregate> processService;

  public RefusedCallCallerWorkflowService(
      final ProcessService<RefusedCallCallerAggregate> processService) {

    this.processService = processService;

  }

  public RefusedCallCallerAggregate startWorkflow() {

    return processService.startWorkflow(new RefusedCallCallerAggregate());

  }

}
