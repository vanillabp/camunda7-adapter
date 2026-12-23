package io.vanillabp.camunda7.it;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * Owns <code>MessageEventProcess</code>. The message of its throw event is sent by a bean of the
 * application, {@link InformedCustomers}, which the model names in an expression. The check of the
 * task wiring does not look at message events, so no <code>&#64;WorkflowTask</code> method can
 * serve one.
 */
@Service
@Profile("message-event")
@WorkflowService(
    workflowAggregateClass = MessageEventAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "MessageEventProcess"))
public class MessageEventWorkflowService {

  private final ProcessService<MessageEventAggregate> processService;

  public MessageEventWorkflowService(
      final ProcessService<MessageEventAggregate> processService) {

    this.processService = processService;

  }

  public MessageEventAggregate start(
      final MessageEventAggregate aggregate) {

    return processService.startWorkflow(aggregate);

  }

  @WorkflowTask
  public void prepareTheMessage(
      final MessageEventAggregate aggregate) {

    aggregate.setPrepared(true);

  }

}
