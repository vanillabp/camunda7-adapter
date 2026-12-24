package io.vanillabp.camunda7.it;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;

/**
 * Owns <code>MessageEventBeanProcess</code> and has no method for its event. The model names the
 * bean {@link InformedCustomers} there.
 */
@Service
@Profile("message-event-bean")
@WorkflowService(
    workflowAggregateClass = MessageEventAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "MessageEventBeanProcess"))
public class MessageEventBeanWorkflowService {

  private final ProcessService<MessageEventAggregate> processService;

  public MessageEventBeanWorkflowService(
      final ProcessService<MessageEventAggregate> processService) {

    this.processService = processService;

  }

  public MessageEventAggregate start(
      final MessageEventAggregate aggregate) {

    return processService.startWorkflow(aggregate);

  }

}
