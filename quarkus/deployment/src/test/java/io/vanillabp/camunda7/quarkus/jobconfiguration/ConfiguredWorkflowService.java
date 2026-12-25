package io.vanillabp.camunda7.quarkus.jobconfiguration;

import io.vanillabp.camunda7.quarkus.workflowended.EndedAggregate;
import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * A workflow whose one task calls a service which nobody called before.
 */
@ApplicationScoped
@WorkflowService(
    workflowAggregateClass = EndedAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "EndedProcess"))
public class ConfiguredWorkflowService {

  @Inject
  ProcessService<EndedAggregate> processService;

  @Inject
  ServiceReadingTheConfiguration service;

  public EndedAggregate startWorkflow() {

    return processService.startWorkflow(new EndedAggregate());

  }

  @WorkflowTask
  public void endedTask(
      final EndedAggregate aggregate) {

    aggregate.setContent("score:%d".formatted(service.highestScore()));

  }

}
