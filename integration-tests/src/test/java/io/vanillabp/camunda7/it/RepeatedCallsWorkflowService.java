package io.vanillabp.camunda7.it;

import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import io.vanillabp.integration.spi.IdempotentCalls;
import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.TaskId;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * Charges a card and sends a mail about the review, in each round of a loop. Both methods fail after
 * their call, the first time in each round. So the engine runs them again, and the calls must not
 * be repeated.
 */
@Service
@Profile("repeated-calls")
@WorkflowService(
    workflowAggregateClass = RepeatedCallsAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "RepeatedCallsProcess"))
public class RepeatedCallsWorkflowService {

  private final ProcessService<RepeatedCallsAggregate> processService;

  private final IdempotentCalls idempotentCalls;

  /** No transaction takes these back, like a call to another system. */
  private final AtomicInteger charges = new AtomicInteger();

  private final AtomicInteger runsOfChargeCard = new AtomicInteger();

  private final AtomicInteger mails = new AtomicInteger();

  private final AtomicInteger runsOfReview = new AtomicInteger();

  public RepeatedCallsWorkflowService(
      final ProcessService<RepeatedCallsAggregate> processService,
      final IdempotentCalls idempotentCalls) {

    this.processService = processService;
    this.idempotentCalls = idempotentCalls;

  }

  public RepeatedCallsAggregate start() {

    return processService.startWorkflow(new RepeatedCallsAggregate());

  }

  public void reviewed(
      final RepeatedCallsAggregate aggregate,
      final boolean anotherRound) {

    final var review = aggregate.getOpenReview();
    aggregate.setOpenReview(null);
    aggregate.setAnotherRound(anotherRound);
    processService.completeUserTask(aggregate, review);

  }

  @WorkflowTask
  public void chargeCard(
      final RepeatedCallsAggregate aggregate) {

    callOnce("chargeCard", charges);
    failTheFirstTimeOfEachRound(runsOfChargeCard);

  }

  @WorkflowTask
  public void review(
      final RepeatedCallsAggregate aggregate,
      @TaskId final String taskId) {

    callOnce("mail", mails);
    aggregate.setOpenReview(taskId);
    failTheFirstTimeOfEachRound(runsOfReview);

  }

  private void callOnce(
      final String name,
      final AtomicInteger calls) {

    idempotentCalls
        .once(
            name, IdempotentCalls.Guarantee.AT_MOST_ONCE,
            calls::incrementAndGet,
            calls::get);

  }

  private static void failTheFirstTimeOfEachRound(
      final AtomicInteger runs) {

    if (runs.incrementAndGet() % 2 == 1) {
      throw new IllegalStateException("fails on purpose, after the call");
    }

  }

  public int charges() {

    return charges.get();

  }

  public int runsOfChargeCard() {

    return runsOfChargeCard.get();

  }

  public int mails() {

    return mails.get();

  }

  public int runsOfReview() {

    return runsOfReview.get();

  }

}
