package io.vanillabp.camunda7.engine;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
    // the wiki says that Quarkus, where the engine builds the pool, has a queue of 3
    assertNull(defaults.getQueueCapacity());
    assertEquals(3, engineExecutor.getQueueSize());
    assertEquals(engineExecutor.getMaxJobsPerAcquisition(), defaults.getMaxJobsPerAcquisition());
    assertEquals(engineExecutor.getLockTimeInMillis(), defaults.getLockTime());
    assertEquals(engineExecutor.getWaitTimeInMillis(), defaults.getWaitTime());
    assertEquals(engineExecutor.getMaxWait(), defaults.getMaxWait());
    assertEquals(engineExecutor.getWaitIncreaseFactor(), defaults.getWaitIncreaseFactor());
    assertEquals(engineExecutor.getBackoffTimeInMillis(), defaults.getBackoffTime());
    assertEquals(engineExecutor.getMaxBackoff(), defaults.getMaxBackoff());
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
    properties.setLockTime(60000);
    properties.setWaitTime(2000);
    properties.setMaxWait(30000);
    properties.setWaitIncreaseFactor(1.5f);
    properties.setBackoffTime(100);
    properties.setMaxBackoff(5000);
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
            + "queue-capacity' is 0. Write 1 or more, or remove the key to keep the default of the platform.");
    assertProblem(
        properties -> properties.setMaxJobsPerAcquisition(0),
        "'"
            + KEY
            + "max-jobs-per-acquisition' is 0. Write 1 or more.");
    assertProblem(properties -> properties.setLockTime(0), "'"
        + KEY
        + "lock-time' is 0. Write 1 or more.");
    assertProblem(properties -> properties.setWaitTime(0), "'"
        + KEY
        + "wait-time' is 0. Write 1 or more.");
    assertProblem(properties -> properties.setBackoffTime(-5), "'"
        + KEY
        + "backoff-time' is -5. Write 0 or more.");
    assertProblem(properties -> properties.setMaxBackoff(-5), "'"
        + KEY
        + "max-backoff' is -5. Write 0 or more.");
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
      properties.setWaitTime(5000);
      properties.setMaxWait(1000);
    }, "'"
        + KEY
        + "max-wait' is 1000, which is shorter than 'wait-time' (5000). Write a 'max-wait' of at least "
        + "5000.");
    // the engine's default max-backoff is 0, so a backoff-time alone would mean no backoff
    assertProblem(
        properties -> properties.setBackoffTime(200),
        "'"
            + KEY
            + "max-backoff' is 0, which is shorter than 'backoff-time' (200). The job executor would then "
            + "not back off at all. Write a 'max-backoff' of at least 200.");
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
    properties.setLockTime(-1);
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
    assertTrue(message.contains("lock-time' is -1"), message);
    assertTrue(message.contains("priority-range-min' is set"), message);
    assertTrue(
        message.contains("The wiki page Configuration lists every key of the job executor with its default."),
        message);
    // a lower bound which is not met does not also count as a contradiction
    assertFalse(message.contains("which is less than 'core-pool-size'"), message);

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
