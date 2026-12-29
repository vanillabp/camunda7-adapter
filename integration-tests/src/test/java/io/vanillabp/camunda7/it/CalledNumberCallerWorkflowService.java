package io.vanillabp.camunda7.it;

import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;

/**
 * A workflow whose call activity hands every variable to a process with an aggregate of its own.
 * Both aggregates have a number as their id.
 */
@Service
@WorkflowService(
    workflowAggregateClass = CalledNumberCallerAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "CalledNumberCallerProcess"))
public class CalledNumberCallerWorkflowService {

  private final ProcessService<CalledNumberCallerAggregate> processService;

  public CalledNumberCallerWorkflowService(
      final ProcessService<CalledNumberCallerAggregate> processService) {

    this.processService = processService;

  }

  public void startWorkflow(
      final Long id) {

    final var aggregate = new CalledNumberCallerAggregate();
    aggregate.setId(id);
    processService.startWorkflow(aggregate);

  }

}
