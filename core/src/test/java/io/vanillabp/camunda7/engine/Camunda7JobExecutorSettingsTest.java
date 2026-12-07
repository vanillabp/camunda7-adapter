package io.vanillabp.camunda7.engine;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.OptionalInt;
import java.util.function.Consumer;

import org.camunda.bpm.engine.impl.cfg.StandaloneProcessEngineConfiguration;
import org.camunda.bpm.engine.impl.jobexecutor.DefaultJobExecutor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The keys below <code>vanillabp.adapters.&lt;id&gt;.job-executor</code>: their defaults are the
 * engine's, each key reaches the engine, and a wrong value ends the start with a message which
 * says what to write. Whether the platforms pass the keys on is {@code Camunda7JobExecutorKeysTest}
 * of each platform. How the order keys meet the due-date sleep is
 * {@link Camunda7AcquireByPriorityWhileSleepingTest}.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7JobExecutorSettingsTest {

  private static final String ADAPTER_ID = "c7";

  private static final String KEY = "vanillabp.adapters.c7.job-executor.";

  @Test
  @DisplayName("every default is the one the engine builds")
  public void everyDefaultIsTheEngines() {

    final var defaults = new Camunda7JobExecutorProperties();
    final var engineExecutor = new DefaultJobExecutor();
    final var engineConfiguration = new StandaloneProcessEngineConfiguration();

    assertEquals(engineExecutor.getCorePoolSize(), defaults.getCorePoolSize());
    assertEquals(engineExecutor.getMaxPoolSize(), defaults.getMaxPoolSize());
    // version 1's starter had a queue of 3 as well
    assertEquals(engineExecutor.getQueueSize(), defaults.getQueueCapacity());
    assertEquals(3, defaults.getQueueCapacity());
    assertEquals(engineExecutor.getMaxJobsPerAcquisition(), defaults.getMaxJobsPerAcquisition());
    assertEquals(engineExecutor.getLockTimeInMillis(), Duration.parse(defaults.getLockTime()).toMillis());
    assertEquals(engineExecutor.getWaitTimeInMillis(), Duration.parse(defaults.getWaitTime()).toMillis());
    assertEquals(engineExecutor.getMaxWait(), Duration.parse(defaults.getMaxWait()).toMillis());
    assertEquals(engineExecutor.getWaitIncreaseFactor(), defaults.getWaitIncreaseFactor());
    assertEquals(engineExecutor.getBackoffTimeInMillis(), Duration.parse(defaults.getBackoffTime()).toMillis());
    assertEquals(engineExecutor.getMaxBackoff(), Duration.parse(defaults.getMaxBackoff()).toMillis());
    assertEquals(engineExecutor.getBackoffDecreaseThreshold(), defaults.getBackoffDecreaseThreshold());
    assertEquals(engineConfiguration.isJobExecutorAcquireByPriority(), defaults.isAcquireByPriority());
    assertEquals(engineConfiguration.isJobExecutorPreferTimerJobs(), defaults.isPreferTimerJobs());
    assertNull(defaults.getPriorityRangeMin());
    assertNull(defaults.getPriorityRangeMax());

  }

  @Test
  @DisplayName("the defaults leave the engine as it would build itself")
  public void theDefaultsChangeNothing() {

    final var defaults = new Camunda7JobExecutorProperties();
    final var configuration = new StandaloneProcessEngineConfiguration();
    final var jobExecutor = new DefaultJobExecutor();

    assertDoesNotThrow(() -> Camunda7JobExecutorSettings.validate(ADAPTER_ID, defaults));
    Camunda7JobExecutorSettings.applyThreadPoolTo(jobExecutor, defaults);
    Camunda7JobExecutorSettings.applyTo(configuration, jobExecutor, defaults);

    final var untouched = new DefaultJobExecutor();
    final var untouchedConfiguration = new StandaloneProcessEngineConfiguration();
    assertEquals(untouched.getCorePoolSize(), jobExecutor.getCorePoolSize());
    assertEquals(untouched.getMaxPoolSize(), jobExecutor.getMaxPoolSize());
    assertEquals(untouched.getQueueSize(), jobExecutor.getQueueSize());
    assertEquals(untouched.getMaxJobsPerAcquisition(), jobExecutor.getMaxJobsPerAcquisition());
    assertEquals(untouched.getLockTimeInMillis(), jobExecutor.getLockTimeInMillis());
    assertEquals(untouched.getWaitTimeInMillis(), jobExecutor.getWaitTimeInMillis());
    assertEquals(untouched.getMaxWait(), jobExecutor.getMaxWait());
    assertEquals(untouched.getWaitIncreaseFactor(), jobExecutor.getWaitIncreaseFactor());
    assertEquals(untouched.getBackoffTimeInMillis(), jobExecutor.getBackoffTimeInMillis());
    assertEquals(untouched.getMaxBackoff(), jobExecutor.getMaxBackoff());
    assertEquals(untouched.getBackoffDecreaseThreshold(), jobExecutor.getBackoffDecreaseThreshold());
    assertEquals(untouchedConfiguration.isJobExecutorAcquireByPriority(), configuration
        .isJobExecutorAcquireByPriority());
    assertEquals(untouchedConfiguration.isJobExecutorPreferTimerJobs(), configuration.isJobExecutorPreferTimerJobs());
    assertEquals(untouchedConfiguration.getJobExecutorPriorityRangeMin(), configuration
        .getJobExecutorPriorityRangeMin());
    assertEquals(untouchedConfiguration.getJobExecutorPriorityRangeMax(), configuration
        .getJobExecutorPriorityRangeMax());

  }

  @Test
  @DisplayName("every key reaches the job executor or the engine configuration")
  public void everyKeyReachesTheEngine() {

    final var properties = new Camunda7JobExecutorProperties();
    properties.setCorePoolSize(4);
    properties.setMaxPoolSize(20);
    properties.setQueueCapacity(50);
    properties.setMaxJobsPerAcquisition(7);
    properties.setLockTime("PT1M");
    properties.setWaitTime("PT2S");
    properties.setMaxWait("PT30S");
    properties.setWaitIncreaseFactor(1.5f);
    properties.setBackoffTime("PT0.1S");
    properties.setMaxBackoff("PT5S");
    properties.setBackoffDecreaseThreshold(50);
    properties.setAcquireByPriority(true);
    properties.setPreferTimerJobs(true);
    properties.setPriorityRangeMin(10L);
    properties.setPriorityRangeMax(90L);
    final var configuration = new StandaloneProcessEngineConfiguration();
    final var jobExecutor = new DefaultJobExecutor();

    assertDoesNotThrow(() -> Camunda7JobExecutorSettings.validate(ADAPTER_ID, properties));
    Camunda7JobExecutorSettings.applyThreadPoolTo(jobExecutor, properties);
    Camunda7JobExecutorSettings.applyTo(configuration, jobExecutor, properties);

    assertEquals(4, jobExecutor.getCorePoolSize());
    assertEquals(20, jobExecutor.getMaxPoolSize());
    assertEquals(50, jobExecutor.getQueueSize());
    assertEquals(7, jobExecutor.getMaxJobsPerAcquisition());
    assertEquals(60000, jobExecutor.getLockTimeInMillis());
    assertEquals(2000, jobExecutor.getWaitTimeInMillis());
    assertEquals(30000, jobExecutor.getMaxWait());
    assertEquals(1.5f, jobExecutor.getWaitIncreaseFactor());
    assertEquals(100, jobExecutor.getBackoffTimeInMillis());
    assertEquals(5000, jobExecutor.getMaxBackoff());
    assertEquals(50, jobExecutor.getBackoffDecreaseThreshold());
    assertTrue(configuration.isJobExecutorAcquireByPriority());
    assertTrue(configuration.isJobExecutorPreferTimerJobs());
    assertEquals(10L, configuration.getJobExecutorPriorityRangeMin());
    assertEquals(90L, configuration.getJobExecutorPriorityRangeMax());

  }

  @Test
  @DisplayName("the order keys leave the order by due date of the sleep in place")
  public void theOrderKeysKeepTheOrderOfTheSleep() {

    final var engine = new Camunda7EngineProperties();
    engine.setSleepUntilSomethingIsDue(true);
    engine
        .getJobExecutor()
        .setAcquireByPriority(true);
    final var configuration = new StandaloneProcessEngineConfiguration();

    Camunda7JobExecutorSleep.applyTo(ADAPTER_ID, configuration, engine);
    Camunda7JobExecutorSettings.applyTo(configuration, new DefaultJobExecutor(), engine.getJobExecutor());

    assertTrue(configuration.isJobExecutorAcquireByDueDate());
    assertTrue(configuration.isJobExecutorAcquireByPriority());

  }

  @Test
  @DisplayName("each value below the smallest one which works is named with what to write")
  public void valuesBelowTheLimitsAreNamed() {

    assertProblem(properties -> properties.setCorePoolSize(0), "'"
        + KEY
        + "core-pool-size' is 0. Write 1 or more.");
    assertProblem(properties -> properties.setMaxPoolSize(-1), "'"
        + KEY
        + "max-pool-size' is -1. Write 1 or more.");
    assertProblem(
        properties -> properties.setQueueCapacity(0),
        "'"
            + KEY
            + "queue-capacity' is 0. Write 1 or more.");
    assertProblem(
        properties -> properties.setMaxJobsPerAcquisition(0),
        "'"
            + KEY
            + "max-jobs-per-acquisition' is 0. Write 1 or more.");
    assertProblem(properties -> properties.setLockTime("PT0S"), "'"
        + KEY
        + "lock-time' is 'PT0S'. Write a duration longer than zero, such as 'PT5S'.");
    assertProblem(properties -> properties.setWaitTime("-PT5S"), "'"
        + KEY
        + "wait-time' is '-PT5S'. Write a duration longer than zero, such as 'PT5S'.");
    assertProblem(properties -> properties.setBackoffTime("-PT0.005S"), "'"
        + KEY
        + "backoff-time' is '-PT0.005S'. Write 'PT0S' or more.");
    assertProblem(properties -> properties.setMaxBackoff("-PT5S"), "'"
        + KEY
        + "max-backoff' is '-PT5S'. Write 'PT0S' or more.");
    assertProblem(
        properties -> properties.setBackoffDecreaseThreshold(-1),
        "'"
            + KEY
            + "backoff-decrease-threshold' is -1. Write 0 or more.");
    assertProblem(
        properties -> properties.setWaitIncreaseFactor(1),
        "'"
            + KEY
            + "wait-increase-factor' is 1.0. Write a number greater than 1.");
    assertProblem(
        properties -> properties.setWaitIncreaseFactor(Float.NaN),
        "'"
            + KEY
            + "wait-increase-factor' is NaN. Write a number greater than 1.");

  }

  @Test
  @DisplayName("two keys which contradict each other are named with what to write")
  public void contradictionsAreNamed() {

    assertProblem(properties -> {
      properties.setCorePoolSize(5);
      properties.setMaxPoolSize(4);
    }, "'"
        + KEY
        + "max-pool-size' is 4, which is less than 'core-pool-size' (5). Write a 'max-pool-size' of at "
        + "least 5, or a smaller 'core-pool-size'.");
    assertProblem(properties -> {
      properties.setWaitTime("PT5S");
      properties.setMaxWait("PT1S");
    }, "'"
        + KEY
        + "max-wait' is 'PT1S', which is shorter than 'wait-time' ('PT5S'). Write a 'max-wait' of at least "
        + "'PT5S'.");
    // the engine's default max-backoff is 0, so a backoff-time alone would mean no backoff
    assertProblem(
        properties -> properties.setBackoffTime("PT0.2S"),
        "'"
            + KEY
            + "max-backoff' is 'PT0S', which is shorter than 'backoff-time' ('PT0.2S'). The job executor would "
            + "then not back off at all. Write a 'max-backoff' of at least 'PT0.2S'.");
    assertProblem(properties -> {
      properties.setAcquireByPriority(true);
      properties.setPriorityRangeMin(10L);
      properties.setPriorityRangeMax(5L);
    }, "'"
        + KEY
        + "priority-range-min' is 10, which is greater than 'priority-range-max' (5).");
    assertProblem(
        properties -> properties.setPriorityRangeMax(5L),
        "'"
            + KEY
            + "priority-range-max' is set, but the engine reads the priority range only while it fetches "
            + "jobs by priority. Add '"
            + KEY
            + "acquire-by-priority: true', or remove the range.");

  }

  @Test
  @DisplayName("every wrong value is named in one message, so one restart fixes them all")
  public void everyWrongValueIsNamedAtOnce() {

    final var properties = new Camunda7JobExecutorProperties();
    properties.setCorePoolSize(0);
    properties.setLockTime("-PT1S");
    properties.setPriorityRangeMin(1L);

    final var explanation = assertThrows(
        Camunda7StartupExplanation.class,
        () -> Camunda7JobExecutorSettings.validate(ADAPTER_ID, properties));

    final var message = explanation.getMessage();
    assertTrue(
        message.startsWith("Camunda 7 adapter 'c7' could not start its engine, because of its job executor "
            + "settings:"),
        message);
    assertTrue(message.contains("core-pool-size' is 0"), message);
    assertTrue(message.contains("lock-time' is '-PT1S'"), message);
    assertTrue(message.contains("priority-range-min' is set"), message);
    assertTrue(
        message.contains("The wiki page Configuration lists every key of the job executor with its default."),
        message);
    // a lower bound which is not met does not also count as a contradiction
    assertFalse(message.contains("which is less than 'core-pool-size'"), message);

  }

  @Test
  @DisplayName("a time is an ISO-8601 duration, and the engine gets it in milliseconds")
  public void aTimeIsAnIsoDuration() {

    final var properties = new Camunda7JobExecutorProperties();
    properties.setLockTime("PT1H30M");
    properties.setWaitTime(" PT0.25S ");
    properties.setMaxWait("P1D");
    assertDoesNotThrow(() -> Camunda7JobExecutorSettings.validate(ADAPTER_ID, properties));
    final var jobExecutor = new DefaultJobExecutor();
    Camunda7JobExecutorSettings.applyTo(new StandaloneProcessEngineConfiguration(), jobExecutor, properties);
    assertEquals(90 * 60 * 1000, jobExecutor.getLockTimeInMillis());
    assertEquals(250, jobExecutor.getWaitTimeInMillis());
    assertEquals(24L * 60 * 60 * 1000, jobExecutor.getMaxWait());

  }

  @Test
  @DisplayName("a number without a unit ends the start and shows the ISO form it probably meant")
  public void aNumberWithoutAUnitEndsTheStart() {

    assertProblem(
        properties -> properties.setLockTime("300000"),
        "'"
            + KEY
            + "lock-time' is 300000, a number without a unit. Spring Boot reads such a number as milliseconds "
            + "and Quarkus as seconds, so VanillaBP reads neither. Write an ISO-8601 duration: 'PT5M' if you "
            + "meant 300000 milliseconds, or 'PT83H20M' if you meant 300000 seconds.");
    assertProblem(properties -> properties.setBackoffTime("0"), "'"
        + KEY
        + "backoff-time' is 0, a number without a unit. Write it as an ISO-8601 duration: 'PT0S'.");
    assertProblem(properties -> properties.setWaitTime("0"), "'"
        + KEY
        + "wait-time' is 0, a number without a unit. Write an ISO-8601 duration of one millisecond or longer, "
        + "such as 'PT5S'.");
    assertProblem(properties -> properties.setMaxBackoff("-5"), "'"
        + KEY
        + "max-backoff' is -5, a negative number without a unit. Write an ISO-8601 duration of 'PT0S' or more.");
    assertProblem(properties -> properties.setLockTime("99999999999999999999"), "'"
        + KEY
        + "lock-time' is 99999999999999999999, a number without a unit and longer than the engine can count.");

  }

  @Test
  @DisplayName("a duration which is not ISO-8601 ends the start, and Spring Boot's simple form gets its ISO form")
  public void aDurationWhichIsNotIsoEndsTheStart() {

    assertProblem(properties -> properties.setWaitTime("5s"), "'"
        + KEY
        + "wait-time' is '5s'. Write it as an ISO-8601 duration: 'PT5S'.");
    assertProblem(properties -> properties.setMaxWait("2m"), "'"
        + KEY
        + "max-wait' is '2m'. Write it as an ISO-8601 duration: 'PT2M'.");
    assertProblem(properties -> properties.setLockTime("1500ms"), "'"
        + KEY
        + "lock-time' is '1500ms'. Write it as an ISO-8601 duration: 'PT1.5S'.");
    assertProblem(
        properties -> properties.setLockTime("five minutes"),
        "'"
            + KEY
            + "lock-time' is 'five minutes', which is no ISO-8601 duration. Write one such as 'PT5S' for five "
            + "seconds or 'PT5M' for five minutes.");
    assertProblem(properties -> properties.setLockTime(" "), "'"
        + KEY
        + "lock-time' is empty. Write an ISO-8601 duration such as 'PT5S', or remove the key to keep the "
        + "default.");

  }

  @Test
  @DisplayName("a duration the engine cannot count in its type ends the start")
  public void aDurationTheEngineCannotCountEndsTheStart() {

    // the engine keeps lock-time, wait-time and backoff-time in an int of milliseconds
    assertProblem(properties -> properties.setLockTime("P30D"), "'"
        + KEY
        + "lock-time' is 'P30D', which is longer than the engine can count. Write at most "
        + "'PT596H31M23.647S'.");
    assertDoesNotThrow(() -> {
      final var properties = new Camunda7JobExecutorProperties();
      properties.setLockTime("PT596H31M23.647S");
      Camunda7JobExecutorSettings.validate(ADAPTER_ID, properties);
    });
    // max-wait is a long, and only a duration beyond a long of milliseconds overflows
    assertProblem(properties -> properties.setMaxWait("PT9223372036854775807S"), "'"
        + KEY
        + "max-wait' is 'PT9223372036854775807S', which is longer than the engine can count.");
    assertProblem(properties -> properties.setWaitTime("PT0.0005S"), "'"
        + KEY
        + "wait-time' is 'PT0.0005S'. The engine counts whole milliseconds, so write a duration without a part "
        + "of a millisecond.");

  }

  @Test
  @DisplayName("more job threads than connections in the engine's datasource are warned about, and an unknown pool is not")
  public void moreThreadsThanConnectionsAreWarnedAbout() {

    final var properties = new Camunda7JobExecutorProperties();
    properties.setMaxPoolSize(25);

    final var warning = Camunda7JobExecutorSettings
        .connectionPoolWarning(ADAPTER_ID, properties, OptionalInt.of(10))
        .orElseThrow();
    assertEquals(
        "Camunda 7 adapter 'c7': '"
            + KEY
            + "max-pool-size' is 25, but the datasource of the engine opens at most 10 connections. Each job "
            + "holds one connection while it runs, so the job threads above 10 wait for a connection instead of "
            + "working, and they keep the application's own requests waiting as well. Write a 'max-pool-size' "
            + "of at most 10, or give the datasource a bigger pool.",
        warning);
    assertTrue(Camunda7JobExecutorSettings
        .connectionPoolWarning(ADAPTER_ID, properties, OptionalInt.of(25))
        .isEmpty());
    assertTrue(Camunda7JobExecutorSettings
        .connectionPoolWarning(ADAPTER_ID, properties, OptionalInt.empty())
        .isEmpty());

  }

  private static void assertProblem(
      final Consumer<Camunda7JobExecutorProperties> configure,
      final String expected) {

    final var properties = new Camunda7JobExecutorProperties();
    configure.accept(properties);
    final var explanation = assertThrows(
        Camunda7StartupExplanation.class,
        () -> Camunda7JobExecutorSettings.validate(ADAPTER_ID, properties));
    assertTrue(explanation.getMessage().contains(expected), explanation::getMessage);

  }

}
