package io.vanillabp.camunda7.it;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.MultiInstanceElement;
import io.vanillabp.spi.service.MultiInstanceIndex;
import io.vanillabp.spi.service.MultiInstanceTotal;
import io.vanillabp.spi.service.TaskEvent;
import io.vanillabp.spi.service.TaskException;
import io.vanillabp.spi.service.TaskId;
import io.vanillabp.spi.service.TaskParam;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * Its methods serve message throw events and message end events. Where one method serves both
 * kinds, the test sees that the two behave the same.
 */
@Service
@Profile("message-event")
@WorkflowService(
    workflowAggregateClass = MessageEventAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "MessageEventProcess"),
    secondaryBpmnProcesses = {
        @BpmnProcess(bpmnProcessId = "MessageEventOpenProcess"), @BpmnProcess(
            bpmnProcessId = "MessageEventErrorProcess"), @BpmnProcess(
                bpmnProcessId = "MessageEventUncaughtProcess"), @BpmnProcess(
                    bpmnProcessId = "MessageEventUncaughtAtTheEndProcess"), @BpmnProcess(
                        bpmnProcessId = "MessageEventLostAtTheEndProcess"), @BpmnProcess(
                            bpmnProcessId = "MessageEventCancelProcess"), @BpmnProcess(
                                bpmnProcessId = "MessageEventRoundsProcess")
    })
public class MessageEventWorkflowService {

  private final ProcessService<MessageEventAggregate> processService;

  private final InformedCustomers customers;

  public MessageEventWorkflowService(
      final ProcessService<MessageEventAggregate> processService,
      final InformedCustomers customers) {

    this.processService = processService;
    this.customers = customers;

  }

  public MessageEventAggregate start(
      final MessageEventAggregate aggregate) {

    return processService.startWorkflow(aggregate);

  }

  public void receiptArrived(
      final MessageEventAggregate aggregate) {

    processService.completeTask(aggregate, aggregate.getTaskId());

  }

  public void messageLost(
      final MessageEventAggregate aggregate) {

    processService.cancelTask(aggregate, aggregate.getTaskId(), "MESSAGE_LOST");

  }

  public void stopInforming(
      final MessageEventAggregate aggregate) {

    processService.correlateMessage(aggregate, "StopInforming");

  }

  @WorkflowTask
  public void informTheCustomer(
      final MessageEventAggregate aggregate) {

    aggregate.appendResult("informed");
    customers.connect();
    customers.send();

  }

  // named by the id of the event and not by the task definition
  @WorkflowTask(id = "ME_Goodbye")
  public void theLastMessage(
      final MessageEventAggregate aggregate) {

    aggregate.appendResult("goodbye");
    customers.sayGoodbye();

  }

  @WorkflowTask(id = "MEU_End")
  public void neverReached(
      final MessageEventAggregate aggregate) {

    aggregate.appendResult("must-never-be-visible");

  }

  @WorkflowTask
  public void waitForTheReceipt(
      final MessageEventAggregate aggregate,
      @TaskId final String taskId,
      @TaskEvent final TaskEvent.Event event) {

    if (event == TaskEvent.Event.CREATED) {
      aggregate.setTaskId(taskId);
    }
    aggregate.appendResult(event.name().toLowerCase());

  }

  @WorkflowTask
  public void refuseTheMessage(
      final MessageEventAggregate aggregate) {

    aggregate.appendResult("refused");
    throw new TaskException("MESSAGE_REFUSED");

  }

  @WorkflowTask
  public void lostMessageHandled(
      final MessageEventAggregate aggregate) {

    aggregate.appendResult("handled");

  }

  @WorkflowTask
  public void informOneOfThem(
      final MessageEventAggregate aggregate,
      @MultiInstanceElement("MER_Sub") final String item,
      @MultiInstanceIndex("MER_Sub") final int index,
      @MultiInstanceTotal("MER_Sub") final int total,
      @TaskParam("channel") final String channel) {

    aggregate.appendResult("%s %d/%d %s".formatted(item, index, total, channel));

  }

}
