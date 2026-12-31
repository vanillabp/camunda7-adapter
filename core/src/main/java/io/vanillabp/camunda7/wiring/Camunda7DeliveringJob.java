package io.vanillabp.camunda7.wiring;

import io.vanillabp.integration.spi.observability.BpmsStep;
import io.vanillabp.integration.spi.observability.DebugTrail;

/**
 * The engine job which is delivering right now, asked on the thread executing it.
 * <p>
 * Camunda 7 hands a task to the application while it executes a job. That is the
 * <code>asyncBefore</code> continuation of a service-like task, or the continuation which
 * moved the token to a user task. That job names the delivery. It keeps its ID while the
 * engine lowers its retries and hands the same work out again. The next activation of the
 * element gets a job of its own. That is exactly the contract of
 * {@link io.vanillabp.integration.adapter.spi.workflowtask.TaskInvocationContext#getDeliveryId()}
 * and of
 * {@link io.vanillabp.integration.adapter.spi.workflowtask.TaskInvocationContext#getRepetitionId()}.
 * <p>
 * Where no job is running, nothing is named. An engine command which an application thread
 * drives creates and cancels tasks as well. A delivery there is covered by the caller's own
 * transaction.
 */
final class Camunda7DeliveringJob {

  private Camunda7DeliveringJob() {

  }

  /**
   * @return The ID of the job the engine is executing on the calling thread, or
   *         <code>null</code> where no job is executing
   */
  static String idOnThisThread() {

    final var job = onThisThread();
    return job == null
        ? null
        : job.getId();

  }

  /**
   * How a line of the trail names the job at hand.
   *
   * @return What to write
   */
  static String describe() {

    final var jobId = idOnThisThread();
    return jobId == null
        ? "no job"
        : "job '%s'".formatted(jobId);

  }

  /**
   * Writes into the trail that a delivery failed and what that means for the engine. The
   * attempts are read from the job in memory. What the engine makes of them is decided after the
   * delivery, because the model may have a retry rule of its own.
   *
   * @param failure What the engine gets instead of an outcome
   */
  static void handBackTheFailure(
      final RuntimeException failure) {

    final var job = onThisThread();
    if (job == null) {
      DebugTrail
          .step(
              BpmsStep.HANDED_BACK_TO_BPMS,
              "a failure with {}. No job runs, so whoever called the engine gets it",
              failure.getClass().getName());
      return;
    }
    DebugTrail
        .step(
            BpmsStep.HANDED_BACK_TO_BPMS,
            "a failure with {}. Job '{}' had {} attempt(s) left with this one, and its retry rule says when the next one follows",
            failure.getClass().getName(),
            job.getId(),
            job.getRetries());

  }

  private static org.camunda.bpm.engine.impl.persistence.entity.JobEntity onThisThread() {

    final var jobExecution = org.camunda.bpm.engine.impl.context.Context.getJobExecutorContext();
    if (jobExecution == null) {
      return null;
    }
    return jobExecution.getCurrentJob();

  }

}
