package io.vanillabp.camunda7.engine;

import java.time.Duration;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Pattern;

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
 * The times are ISO-8601 durations. The engine counts milliseconds in an <code>int</code> or a
 * <code>long</code>, so a duration which does not fit ends the start like any other wrong value.
 * <p>
 * The due-date sleep (<code>sleep-until-something-is-due</code>) sets the order by due date
 * itself. The keys here do not touch that. Decision 71 in the repository's DECISIONS.md says
 * which keys meet the sleep, and why each of them is fine.
 */
public final class Camunda7JobExecutorSettings {

  /** A number without a unit, which Spring Boot reads as milliseconds and Quarkus as seconds. */
  private static final Pattern BARE_NUMBER = Pattern.compile("[+-]?\\d+");

  /** Spring Boot's simple form of a duration, such as <code>5s</code> or <code>300ms</code>. */
  private static final Pattern SIMPLE_FORM = Pattern.compile("([+-]?\\d+)\\s*(ns|us|ms|s|m|h|d)");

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

    validate(adapterId, properties, Camunda7AdditionalSettings.none(adapterId));

  }

  /**
   * Checks every key of the job executor and every additional key of a fork, and names all wrong
   * values in one message. So one restart is enough to fix them, whichever file declares the key.
   * It runs before the platform builds the thread pool.
   *
   * @param adapterId The adapter id whose engine is being built
   * @param properties The adapter id's job executor settings
   * @param additionalSettings The values of the additional keys of the adapter id, see
   *          {@link Camunda7AdditionalKeys}
   * @throws Camunda7StartupExplanation Naming each wrong value and what to write instead
   */
  public static void validate(
      final String adapterId,
      final Camunda7JobExecutorProperties properties,
      final Camunda7AdditionalSettings additionalSettings) {

    explain(adapterId, problemsOf(adapterId, properties), additionalSettings.problems());

  }

  /**
   * Checks every key of the engine which the start can check before the engine exists: the key
   * <code>history-time-to-live</code>, the keys of the history cleanup, every key of the job
   * executor and every additional key of a fork. All wrong values are named in one message, so
   * one restart is enough to fix them. It runs before the platform builds the thread pool.
   *
   * @param adapterId The adapter id whose engine is being built
   * @param properties The adapter id's engine settings
   * @param additionalSettings The values of the additional keys of the adapter id, see
   *          {@link Camunda7AdditionalKeys}
   * @throws Camunda7StartupExplanation Naming each wrong value and what to write instead
   */
  public static void validate(
      final String adapterId,
      final Camunda7EngineProperties properties,
      final Camunda7AdditionalSettings additionalSettings) {

    final var otherProblems = new ArrayList<String>();
    Camunda7HistoryTimeToLive
        .whatIsWrongWith(adapterId, properties.getHistoryTimeToLive())
        .ifPresent(otherProblems::add);
    otherProblems.addAll(Camunda7HistoryCleanup.problemsOf(adapterId, properties.getHistoryCleanup()));
    otherProblems.addAll(additionalSettings.problems());
    explain(adapterId, problemsOf(adapterId, properties.getJobExecutor()), otherProblems);

  }

  /**
   * Ends the start if there is anything to explain.
   *
   * @param problems The wrong values of the job executor
   * @param otherProblems The wrong values of keys outside the job executor
   */
  private static void explain(
      final String adapterId,
      final List<String> problems,
      final List<String> otherProblems) {

    if (problems.isEmpty() && otherProblems.isEmpty()) {
      return;
    }
    if (otherProblems.isEmpty()) {
      throw new Camunda7StartupExplanation(
          "Camunda 7 adapter '%s' could not start its engine, because of its job executor settings:\n  - %s\n"
              .formatted(adapterId, String.join("\n  - ",
                  problems)), "Change each of these values. The wiki page Configuration lists every key of the job executor with its default.", null);
    }
    // a key outside the job executor is wrong as well, so the headline does not say where
    final var all = new ArrayList<String>(problems);
    all.addAll(otherProblems);
    throw new Camunda7StartupExplanation(
        "Camunda 7 adapter '%s' could not start its engine, because of these settings:\n  - %s\n"
            .formatted(adapterId, String.join("\n  - ",
                all)), "Change each of these values. The wiki page Configuration lists every key with its default.", null);

  }

  private static List<String> problemsOf(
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
    atLeastOne(problems, keys.of("queue-capacity"), properties.getQueueCapacity());

    atLeastOne(problems, keys.of("max-jobs-per-acquisition"), properties.getMaxJobsPerAcquisition());
    millis(problems, keys.of("lock-time"), properties.getLockTime(), 1, Integer.MAX_VALUE);
    final var waitTime = millis(problems, keys.of("wait-time"), properties.getWaitTime(), 1, Integer.MAX_VALUE);
    final var maxWait = millis(problems, keys.of("max-wait"), properties.getMaxWait(), 1, Long.MAX_VALUE);
    if (waitTime.isPresent() && maxWait.isPresent() && (maxWait.get() < waitTime.get())) {
      problems
          .add(
              "'%s' is '%s', which is shorter than 'wait-time' ('%s'). Write a 'max-wait' of at least '%s'. For a fixed interval, write the same value for both."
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

    final var backoffTime = millis(problems, keys.of("backoff-time"), properties.getBackoffTime(), 0,
        Integer.MAX_VALUE);
    final var maxBackoff = millis(problems, keys.of("max-backoff"), properties.getMaxBackoff(), 0, Long.MAX_VALUE);
    zeroOrMore(problems, keys.of("backoff-decrease-threshold"), properties.getBackoffDecreaseThreshold());
    if (backoffTime.isPresent() && maxBackoff.isPresent() && (backoffTime.get() > 0) && (maxBackoff
        .get() < backoffTime.get())) {
      // the engine caps every backoff at max-backoff. With the engine's default of 0, a
      // backoff-time alone would mean no backoff at all
      problems
          .add(
              "'%s' is '%s', which is shorter than 'backoff-time' ('%s'). The job executor would then not back off at all. Write a 'max-backoff' of at least '%s'."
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

    return problems;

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
    // validate() made sure that every duration parses and fits the engine's type
    jobExecutor.setLockTimeInMillis((int) millisOf(properties.getLockTime()));
    jobExecutor.setWaitTimeInMillis((int) millisOf(properties.getWaitTime()));
    jobExecutor.setMaxWait(millisOf(properties.getMaxWait()));
    jobExecutor.setWaitIncreaseFactor(properties.getWaitIncreaseFactor());
    jobExecutor.setBackoffTimeInMillis((int) millisOf(properties.getBackoffTime()));
    jobExecutor.setMaxBackoff(millisOf(properties.getMaxBackoff()));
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
   * {@link DefaultJobExecutor} does on Quarkus. Call {@link #validate} first.
   *
   * @param jobExecutor The job executor, before it starts
   * @param properties The adapter id's job executor settings
   */
  public static void applyThreadPoolTo(
      final DefaultJobExecutor jobExecutor,
      final Camunda7JobExecutorProperties properties) {

    jobExecutor.setCorePoolSize(properties.getCorePoolSize());
    jobExecutor.setMaxPoolSize(properties.getMaxPoolSize());
    jobExecutor.setQueueSize(properties.getQueueCapacity());

  }

  /**
   * Says whether the job executor may run more threads than the engine's datasource has
   * connections. Each job runs in a transaction of the engine and holds a connection for as long
   * as it runs, so a thread above the size of the connection pool waits for a connection instead
   * of working. That is legal, so it is a warning and not the end of the start.
   *
   * @param adapterId The adapter id whose engine is being built
   * @param properties The adapter id's job executor settings
   * @param maxConnections The most connections the engine's datasource opens, empty if the
   *        platform cannot read it from that datasource
   * @return The warning to log, empty if there is nothing to say
   */
  public static Optional<String> connectionPoolWarning(
      final String adapterId,
      final Camunda7JobExecutorProperties properties,
      final OptionalInt maxConnections) {

    if (maxConnections.isEmpty() || (properties.getMaxPoolSize() <= maxConnections.getAsInt())) {
      return Optional.empty();
    }
    return Optional
        .of(("Camunda 7 adapter '%s': '%s' is %d, but the datasource of the engine opens at most %d connections. "
            + "Each job holds one connection while it runs, so the job threads above %d wait for a connection "
            + "instead of working, and they keep the application's own requests waiting as well. Write a "
            + "'max-pool-size' of at most %d, or give the datasource a bigger pool.")
            .formatted(
                adapterId,
                new Keys(adapterId).of("max-pool-size"),
                properties.getMaxPoolSize(),
                maxConnections.getAsInt(),
                maxConnections.getAsInt(),
                maxConnections.getAsInt()));

  }

  /**
   * Reads one duration key and checks that the engine can take it, in milliseconds between
   * <code>min</code> and <code>max</code>. A value which cannot be read gets a message which
   * shows the ISO form the developer probably meant.
   *
   * @return The milliseconds, empty if the value is wrong and a problem was added
   */
  private static Optional<Long> millis(
      final List<String> problems,
      final String key,
      final String text,
      final long min,
      final long max) {

    final var value = text == null
        ? ""
        : text.trim();
    if (value.isEmpty()) {
      problems
          .add("'%s' is empty. Write an ISO-8601 duration such as 'PT5S', or remove the key to keep the default."
              .formatted(key));
      return Optional.empty();
    }
    if (BARE_NUMBER.matcher(value).matches()) {
      problems.add(aNumberWithoutAUnit(key, value, min, max));
      return Optional.empty();
    }
    final var simpleForm = SIMPLE_FORM.matcher(value);
    if (simpleForm.matches()) {
      problems
          .add("'%s' is '%s'. Write it as an ISO-8601 duration: '%s'."
              .formatted(key, value, isoOf(Long.parseLong(simpleForm.group(1)), unitOf(simpleForm.group(2)))));
      return Optional.empty();
    }
    final Duration duration;
    final long millis;
    try {
      duration = Duration.parse(value);
      millis = duration.toMillis();
    } catch (DateTimeParseException e) {
      problems
          .add(
              "'%s' is '%s', which is no ISO-8601 duration. Write one such as 'PT5S' for five seconds or 'PT5M' for five minutes."
                  .formatted(key, value));
      return Optional.empty();
    } catch (ArithmeticException e) {
      problems
          .add("'%s' is '%s', which is longer than the engine can count. Write at most '%s'."
              .formatted(key, value, Duration.ofMillis(max)));
      return Optional.empty();
    }
    if ((duration.getNano() % 1_000_000) != 0) {
      problems
          .add(
              "'%s' is '%s'. The engine counts whole milliseconds, so write a duration without a part of a millisecond."
                  .formatted(key, value));
      return Optional.empty();
    }
    if (millis < min) {
      problems
          .add("'%s' is '%s'. Write %s."
              .formatted(key, value, min == 0
                  ? "'PT0S' or more"
                  : "a duration longer than zero, such as 'PT5S'"));
      return Optional.empty();
    }
    if (millis > max) {
      problems
          .add("'%s' is '%s', which is longer than the engine can count. Write at most '%s'."
              .formatted(key, value, Duration.ofMillis(max)));
      return Optional.empty();
    }
    return Optional.of(millis);

  }

  /**
   * The message for a number without a unit. It shows the ISO form of both readings, because
   * nobody can tell which one was meant. The keys of version 1 counted milliseconds, so that
   * reading comes first. The platform words its keys the same way, see decision 76 in the
   * repository's DECISIONS.md.
   */
  private static String aNumberWithoutAUnit(
      final String key,
      final String value,
      final long min,
      final long max) {

    final long amount;
    try {
      amount = Long.parseLong(value);
    } catch (NumberFormatException e) {
      return "'%s' is %s, a number without a unit and longer than the engine can count. Write an ISO-8601 duration of at most '%s'."
          .formatted(key, value, Duration.ofMillis(max));
    }
    final var lowest = min == 0
        ? "'PT0S' or more"
        : "one millisecond or longer, such as 'PT5S'";
    if (amount < 0) {
      return "'%s' is %s, a negative number without a unit. Write an ISO-8601 duration of %s."
          .formatted(key, value, lowest);
    }
    if (amount == 0) {
      return min == 0
          ? "'%s' is %s, a number without a unit. Write it as an ISO-8601 duration: 'PT0S'.".formatted(key, value)
          : "'%s' is %s, a number without a unit. Write an ISO-8601 duration of %s.".formatted(key, value, lowest);
    }
    return "'%s' is %s, a number without a unit. Spring Boot reads such a number as milliseconds and Quarkus as seconds, so VanillaBP reads neither. Write an ISO-8601 duration: '%s' if you meant %s milliseconds, or '%s' if you meant %s seconds."
        .formatted(key, value, isoOf(amount, ChronoUnit.MILLIS), value, isoOf(amount, ChronoUnit.SECONDS), value);

  }

  /** The milliseconds of a duration which {@link #validate} accepted. */
  private static long millisOf(
      final String text) {

    return Duration.parse(text.trim()).toMillis();

  }

  private static String isoOf(
      final long amount,
      final ChronoUnit unit) {

    try {
      return Duration.of(amount, unit).toString();
    } catch (ArithmeticException e) {
      return "PT5S";
    }

  }

  private static ChronoUnit unitOf(
      final String unit) {

    return switch (unit) {
      case "ns" -> ChronoUnit.NANOS;
      case "us" -> ChronoUnit.MICROS;
      case "ms" -> ChronoUnit.MILLIS;
      case "s" -> ChronoUnit.SECONDS;
      case "m" -> ChronoUnit.MINUTES;
      case "h" -> ChronoUnit.HOURS;
      default -> ChronoUnit.DAYS;
    };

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
