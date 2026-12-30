package io.vanillabp.camunda7.it;

import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.TaskId;
import io.vanillabp.spi.service.TaskParam;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * Books a room and a flight, and cancels both. The hotel does not answer the first two times. The
 * airline takes the cancelation and confirms it later.
 */
@Service
@Profile("compensation")
@WorkflowService(
    workflowAggregateClass = CompensationAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "CompensationProcess"))
public class CompensationWorkflowService {

  private final ProcessService<CompensationAggregate> processService;

  /** No transaction takes these back, like a call to another system. */
  private final AtomicInteger callsToTheHotel = new AtomicInteger();

  private final AtomicInteger callsToTheAirline = new AtomicInteger();

  public CompensationWorkflowService(
      final ProcessService<CompensationAggregate> processService) {

    this.processService = processService;

  }

  public CompensationAggregate start(
      final CompensationAggregate aggregate) {

    return processService.startWorkflow(aggregate);

  }

  public void theAirlineConfirms(
      final CompensationAggregate aggregate) {

    processService.completeTask(aggregate, aggregate.getOpenCancelationOfTheFlight());

  }

  @WorkflowTask
  public void bookRoom(
      final CompensationAggregate aggregate) {
    // the test is about the compensation
  }

  @WorkflowTask
  public void bookFlight(
      final CompensationAggregate aggregate) {
    // the test is about the compensation
  }

  @WorkflowTask
  public void cancelRoom(
      final CompensationAggregate aggregate,
      @TaskParam("reason") final String reason) {

    aggregate.setRoomCanceledBecause(reason);
    if (callsToTheHotel.incrementAndGet() < 3) {
      throw new IllegalStateException("fails on purpose");
    }

  }

  @WorkflowTask
  public void cancelFlight(
      final CompensationAggregate aggregate,
      @TaskId final String taskId) {

    aggregate.setOpenCancelationOfTheFlight(taskId);
    callsToTheAirline.incrementAndGet();

  }

  public int callsToTheHotel() {

    return callsToTheHotel.get();

  }

  public int callsToTheAirline() {

    return callsToTheAirline.get();

  }

}
