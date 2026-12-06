package io.vanillabp.camunda7.engine;

import java.util.ArrayList;
import java.util.List;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.jobexecutor.DefaultJobExecutor;
import org.camunda.bpm.engine.impl.jobexecutor.JobExecutor;

/**
 * Checks the keys below <code>vanillabp.adapters.&lt;id&gt;.job-executor.*</code> and hands them to
 * an engine which is about to be built, on both platforms. The keys are described in
 * {@link Camunda7JobExecutorProperties}.
 * <p>
 * The settings go to three places. The thread pool belongs to the platform: on Spring Boot the
 * adapter builds a Spring thread pool for the job executor, and on Quarkus the engine's
 * {@link DefaultJobExecutor} builds its own. How jobs are fetched and locked is a setting of the
 * job executor. The order of the jobs is a setting of the engine configuration, because the
 * engine reads it in the query which fetches the jobs.
 * <p>
 * The due-date sleep (<code>sleep-until-something-is-due</code>) sets the order by due date
 * itself. The keys here do not touch that. Decision 71 in the repository's DECISIONS.md says
 * which keys meet the sleep, and why each of them is fine.
 */
public final class Camunda7JobExecutorSettings {

  private Camunda7JobExecutorSettings() {
    // static helper
  }

  /**
   * Checks every key of the job executor and names all wrong values at once. So one restart is
   * enough to fix them. It runs before the platform builds the thread pool.
   *
   * @param adapterId The adapter id whose engine is being built
   * @param properties The adapter id's job executor settings
   * @throws Camunda7StartupExplanation Naming each wrong value and what to write instead
   */
  public static void validate(
      final String adapterId,
      final Camunda7JobExecutorProperties properties) {

    final var problems = new ArrayList<String>();
    final var keys = new Keys(adapterId);

    atLeastOne(problems, keys.of("core-pool-size"), properties.getCorePoolSize());
    atLeastOne(problems, keys.of("max-pool-size"), properties.getMaxPoolSize());
    if ((properties.getCorePoolSize() >= 1) && (properties.getMaxPoolSize() >= 1) && (properties
        .getMaxPoolSize() < properties.getCorePoolSize())) {
      problems
          .add(
              "'%s' is %d, which is less than 'core-pool-size' (%d). Write a 'max-pool-size' of at least %d, or a smaller 'core-pool-size'."
                  .formatted(
                      keys.of("max-pool-size"),
                      properties.getMaxPoolSize(),
                      properties.getCorePoolSize(),
                      properties.getCorePoolSize()));
    }
    if ((properties.getQueueCapacity() != null) && (properties.getQueueCapacity() < 1)) {
      problems
          .add(
              "'%s' is %d. Write 1 or more, or remove the key to keep the default of the platform."
                  .formatted(keys.of("queue-capacity"), properties.getQueueCapacity()));
    }

    atLeastOne(problems, keys.of("max-jobs-per-acquisition"), properties.getMaxJobsPerAcquisition());
    atLeastOne(problems, keys.of("lock-time"), properties.getLockTime());
    atLeastOne(problems, keys.of("wait-time"), properties.getWaitTime());
    if ((properties.getWaitTime() >= 1) && (properties.getMaxWait() < properties.getWaitTime())) {
      problems
          .add(
              "'%s' is %d, which is shorter than 'wait-time' (%d). Write a 'max-wait' of at least %d. For a fixed interval, write the same value for both."
                  .formatted(
                      keys.of("max-wait"),
                      properties.getMaxWait(),
                      properties.getWaitTime(),
                      properties.getWaitTime()));
    }
    // a comparison which is false for NaN as well
    if (!(properties.getWaitIncreaseFactor() > 1)) {
      problems
          .add(
              "'%s' is %s. Write a number greater than 1. For a fixed interval, write the same value for 'wait-time' and 'max-wait' instead."
                  .formatted(keys.of("wait-increase-factor"), properties.getWaitIncreaseFactor()));
    }

    zeroOrMore(problems, keys.of("backoff-time"), properties.getBackoffTime());
    zeroOrMore(problems, keys.of("max-backoff"), properties.getMaxBackoff());
    zeroOrMore(problems, keys.of("backoff-decrease-threshold"), properties.getBackoffDecreaseThreshold());
    if ((properties.getBackoffTime() > 0) && (properties.getMaxBackoff() >= 0) && (properties
        .getMaxBackoff() < properties.getBackoffTime())) {
      // the engine caps every backoff at max-backoff. With the engine's default of 0, a
      // backoff-time alone would mean no backoff at all
      problems
          .add(
              "'%s' is %d, which is shorter than 'backoff-time' (%d). The job executor would then not back off at all. Write a 'max-backoff' of at least %d."
                  .formatted(
                      keys.of("max-backoff"),
                      properties.getMaxBackoff(),
                      properties.getBackoffTime(),
                      properties.getBackoffTime()));
    }

    final var min = properties.getPriorityRangeMin();
    final var max = properties.getPriorityRangeMax();
    if ((min != null) && (max != null) && (min > max)) {
      problems
          .add(
              "'%s' is %d, which is greater than 'priority-range-max' (%d). Write a 'priority-range-min' which is not greater than 'priority-range-max'."
                  .formatted(keys.of("priority-range-min"), min, max));
    }
    if (((min != null) || (max != null)) && !properties.isAcquireByPriority()) {
      problems
          .add(
              "'%s' is set, but the engine reads the priority range only while it fetches jobs by priority. Add '%s: true', or remove the range."
                  .formatted(
                      keys.of(min != null
                          ? "priority-range-min"
                          : "priority-range-max"),
                      keys.of("acquire-by-priority")));
    }

    if (problems.isEmpty()) {
      return;
    }
    throw new Camunda7StartupExplanation(
        "Camunda 7 adapter '%s' could not start its engine, because of its job executor settings:\n  - %s\n"
            .formatted(adapterId, String.join("\n  - ",
                problems)), "Change each of these values. The wiki page Configuration lists every key of the job executor with its default.", null);

  }

  /**
   * Hands how jobs are fetched, locked and ordered to the engine. The thread pool is not part of
   * it, see {@link #applyThreadPoolTo}. Call {@link #validate} first.
   *
   * @param configuration The engine configuration, before the engine is built
   * @param jobExecutor The job executor the engine will use
   * @param properties The adapter id's job executor settings
   */
  public static void applyTo(
      final ProcessEngineConfigurationImpl configuration,
      final JobExecutor jobExecutor,
      final Camunda7JobExecutorProperties properties) {

    jobExecutor.setMaxJobsPerAcquisition(properties.getMaxJobsPerAcquisition());
    jobExecutor.setLockTimeInMillis(properties.getLockTime());
    jobExecutor.setWaitTimeInMillis(properties.getWaitTime());
    jobExecutor.setMaxWait(properties.getMaxWait());
    jobExecutor.setWaitIncreaseFactor(properties.getWaitIncreaseFactor());
    jobExecutor.setBackoffTimeInMillis(properties.getBackoffTime());
    jobExecutor.setMaxBackoff(properties.getMaxBackoff());
    jobExecutor.setBackoffDecreaseThreshold(properties.getBackoffDecreaseThreshold());

    // the order is read by the query which fetches jobs. The due-date sleep adds the order by
    // due date on its own, behind these two
    configuration.setJobExecutorAcquireByPriority(properties.isAcquireByPriority());
    configuration.setJobExecutorPreferTimerJobs(properties.isPreferTimerJobs());
    configuration
        .setJobExecutorPriorityRangeMin(properties.getPriorityRangeMin() == null
            ? Long.MIN_VALUE
            : properties.getPriorityRangeMin());
    configuration
        .setJobExecutorPriorityRangeMax(properties.getPriorityRangeMax() == null
            ? Long.MAX_VALUE
            : properties.getPriorityRangeMax());

  }

  /**
   * Sizes the thread pool of a job executor which builds its own, as the engine's
   * {@link DefaultJobExecutor} does on Quarkus. An unset queue keeps the engine's 3. Call
   * {@link #validate} first.
   *
   * @param jobExecutor The job executor, before it starts
   * @param properties The adapter id's job executor settings
   */
  public static void applyThreadPoolTo(
      final DefaultJobExecutor jobExecutor,
      final Camunda7JobExecutorProperties properties) {

    jobExecutor.setCorePoolSize(properties.getCorePoolSize());
    jobExecutor.setMaxPoolSize(properties.getMaxPoolSize());
    if (properties.getQueueCapacity() != null) {
      jobExecutor.setQueueSize(properties.getQueueCapacity());
    }

  }

  private static void atLeastOne(
      final List<String> problems,
      final String key,
      final long value) {

    if (value < 1) {
      problems.add("'%s' is %d. Write 1 or more.".formatted(key, value));
    }

  }

  private static void zeroOrMore(
      final List<String> problems,
      final String key,
      final long value) {

    if (value < 0) {
      problems.add("'%s' is %d. Write 0 or more.".formatted(key, value));
    }

  }

  /** The full names of the keys of one adapter id, as a developer writes them. */
  private record Keys(
                      String adapterId) {

    String of(
        final String key) {

      return "vanillabp.adapters.%s.job-executor.%s".formatted(adapterId, key);

    }

  }

}
