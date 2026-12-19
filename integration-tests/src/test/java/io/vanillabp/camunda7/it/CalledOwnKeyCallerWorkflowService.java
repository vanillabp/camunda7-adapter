package io.vanillabp.camunda7.it;

import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;

/**
 * A workflow whose call activity hands its business key to {@code CalledOwnChildProcess}, as
 * a modeller writes it. That process has an aggregate of its own, so the key names an
 * aggregate it does not have.
 */
@Service
@WorkflowService(
    workflowAggregateClass = CalledOwnKeyCallerAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "CalledOwnKeyCallerProcess"))
public class CalledOwnKeyCallerWorkflowService {

  private final ProcessService<CalledOwnKeyCallerAggregate> processService;

  public CalledOwnKeyCallerWorkflowService(
      final ProcessService<CalledOwnKeyCallerAggregate> processService) {

    this.processService = processService;

  }

  public CalledOwnKeyCallerAggregate startWorkflow() {

    return processService.startWorkflow(new CalledOwnKeyCallerAggregate());

  }

}
