package io.vanillabp.camunda7.it;

import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;

/**
 * A workflow whose call activity hands every variable to {@code CalledOwnChildProcess}, the id
 * of its own aggregate among them. That process has an aggregate of its own, and its id
 * attribute has the same name.
 */
@Service
@WorkflowService(
    workflowAggregateClass = CalledOwnIdCallerAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "CalledOwnIdCallerProcess"))
public class CalledOwnIdCallerWorkflowService {

  private final ProcessService<CalledOwnIdCallerAggregate> processService;

  public CalledOwnIdCallerWorkflowService(
      final ProcessService<CalledOwnIdCallerAggregate> processService) {

    this.processService = processService;

  }

  public CalledOwnIdCallerAggregate startWorkflow() {

    return processService.startWorkflow(new CalledOwnIdCallerAggregate());

  }

}
