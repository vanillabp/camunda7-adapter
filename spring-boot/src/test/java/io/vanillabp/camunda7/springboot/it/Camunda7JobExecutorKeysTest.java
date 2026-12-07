package io.vanillabp.camunda7.springboot.it;

import javax.sql.DataSource;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.spring.components.jobexecutor.SpringJobExecutor;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.datasource.SimpleDriverDataSource;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import io.vanillabp.camunda7.springboot.Camunda7AdapterConfiguration;
import io.vanillabp.camunda7.springboot.engine.Camunda7EngineHolder;
import io.vanillabp.camunda7.springboot.processservice.Camunda7ProcessServiceConfiguration;
import io.vanillabp.integration.processservice.SpringBootMigrationAdapterAutoConfiguration;
import io.vanillabp.integration.test.utils.CapturedOutput;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.workflowmodule.WorkflowModuleAutoConfiguration;

/**
 * The keys below <code>vanillabp.adapters.&lt;id&gt;.job-executor</code> on a booted Spring Boot
 * application: without them the job executor is what the adapter built before the keys existed,
 * with them each value reaches the thread pool, the job executor or the engine, and a wrong value
 * ends the start. The checks themselves and the engine's defaults are
 * {@code Camunda7JobExecutorSettingsTest} in the core.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7JobExecutorKeysTest {

  private static final String KEY = "vanillabp.adapters.c7.job-executor.";

  private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
      .withInitializer(new ConfigDataApplicationContextInitializer())
      .withConfiguration(
          AutoConfigurations.of(
              org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration.class,
              org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration.class,
              Camunda7AdapterConfiguration.class,
              Camunda7ProcessServiceConfiguration.class,
              WorkflowModuleAutoConfiguration.class,
              SpringBootMigrationAdapterAutoConfiguration.class));

  private static ProcessEngineConfigurationImpl engineConfigurationOf(
      final org.springframework.context.ApplicationContext context) {

    return (ProcessEngineConfigurationImpl) context
        .getBean(Camunda7EngineHolder.class)
        .getProcessEngine()
        .getProcessEngineConfiguration();

  }

  private static ThreadPoolTaskExecutor threadPoolOf(
      final ProcessEngineConfigurationImpl configuration) {

    return (ThreadPoolTaskExecutor) ((SpringJobExecutor) configuration.getJobExecutor()).getTaskExecutor();

  }

  private static String rootMessageOf(
      final Throwable failure) {

    var cause = failure;
    while (cause.getCause() != null) {
      cause = cause.getCause();
    }
    return cause.getMessage();

  }

  @Test
  @DisplayName("without a key the job executor is the one the adapter built before")
  public void withoutAKeyNothingChanges() {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-job-executor-defaults;DB_CLOSE_DELAY=-1")
        .run(context -> {

          Assertions.assertNull(context.getStartupFailure(), "context should start");
          final var configuration = engineConfigurationOf(context);
          final var pool = threadPoolOf(configuration);
          Assertions.assertEquals(3, pool.getCorePoolSize());
          Assertions.assertEquals(10, pool.getMaxPoolSize());
          // as Camunda's starter of version 1 and the engine on Quarkus
          Assertions.assertEquals(3, pool.getQueueCapacity());
          final var jobExecutor = configuration.getJobExecutor();
          Assertions.assertEquals(3, jobExecutor.getMaxJobsPerAcquisition());
          Assertions.assertEquals(300000, jobExecutor.getLockTimeInMillis());
          Assertions.assertEquals(5000, jobExecutor.getWaitTimeInMillis());
          Assertions.assertFalse(configuration.isJobExecutorAcquireByPriority());
          Assertions.assertFalse(configuration.isJobExecutorPreferTimerJobs());
          Assertions.assertEquals(Long.MIN_VALUE, configuration.getJobExecutorPriorityRangeMin());
          Assertions.assertEquals(Long.MAX_VALUE, configuration.getJobExecutorPriorityRangeMax());

        });

  }

  @Test
  @DisplayName("each key reaches the thread pool, the job executor or the engine")
  public void eachKeyReachesTheEngine() {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-job-executor-keys;DB_CLOSE_DELAY=-1",
            "vanillabp.adapters.c7.sleep-until-something-is-due=true",
            KEY
                + "core-pool-size=4",
            KEY
                + "max-pool-size=20",
            KEY
                + "queue-capacity=50",
            KEY
                + "max-jobs-per-acquisition=7",
            KEY
                + "lock-time=PT1M",
            KEY
                + "wait-time=PT2S",
            KEY
                + "max-wait=PT30S",
            KEY
                + "wait-increase-factor=1.5",
            KEY
                + "backoff-time=PT0.1S",
            KEY
                + "max-backoff=PT5S",
            KEY
                + "backoff-decrease-threshold=50",
            KEY
                + "acquire-by-priority=true",
            KEY
                + "prefer-timer-jobs=true",
            KEY
                + "priority-range-min=10",
            KEY
                + "priority-range-max=90")
        .run(context -> {

          Assertions.assertNull(context.getStartupFailure(), "context should start");
          final var configuration = engineConfigurationOf(context);
          final var pool = threadPoolOf(configuration);
          Assertions.assertEquals(4, pool.getCorePoolSize());
          Assertions.assertEquals(20, pool.getMaxPoolSize());
          Assertions.assertEquals(50, pool.getQueueCapacity());
          final var jobExecutor = configuration.getJobExecutor();
          Assertions.assertEquals(7, jobExecutor.getMaxJobsPerAcquisition());
          Assertions.assertEquals(60000, jobExecutor.getLockTimeInMillis());
          Assertions.assertEquals(2000, jobExecutor.getWaitTimeInMillis());
          Assertions.assertEquals(30000, jobExecutor.getMaxWait());
          Assertions.assertEquals(1.5f, jobExecutor.getWaitIncreaseFactor());
          Assertions.assertEquals(100, jobExecutor.getBackoffTimeInMillis());
          Assertions.assertEquals(5000, jobExecutor.getMaxBackoff());
          Assertions.assertEquals(50, jobExecutor.getBackoffDecreaseThreshold());
          Assertions.assertTrue(configuration.isJobExecutorAcquireByPriority());
          Assertions.assertTrue(configuration.isJobExecutorPreferTimerJobs());
          Assertions.assertEquals(10L, configuration.getJobExecutorPriorityRangeMin());
          Assertions.assertEquals(90L, configuration.getJobExecutorPriorityRangeMax());
          // the sleep keeps its order by due date behind the priority
          Assertions.assertTrue(configuration.isJobExecutorAcquireByDueDate());

        });

  }

  @Test
  @DisplayName("a wrong value ends the start and says what to write")
  public void aWrongValueEndsTheStart() {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-job-executor-wrong;DB_CLOSE_DELAY=-1",
            KEY
                + "core-pool-size=8",
            KEY
                + "max-pool-size=4",
            KEY
                + "priority-range-min=1")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = rootMessageOf(context.getStartupFailure());
          Assertions.assertTrue(
              message.contains("'"
                  + KEY
                  + "max-pool-size' is 4, which is less than 'core-pool-size' (8)."),
              message);
          Assertions.assertTrue(
              message.contains("Add '"
                  + KEY
                  + "acquire-by-priority: true', or remove the range."),
              message);

        });

  }

  @Test
  @DisplayName("a time without a unit ends the start, although Spring Boot would read it as milliseconds")
  public void aTimeWithoutAUnitEndsTheStart() {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-job-executor-bare;DB_CLOSE_DELAY=-1",
            KEY
                + "lock-time=300000",
            KEY
                + "wait-time=5s")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = rootMessageOf(context.getStartupFailure());
          Assertions.assertTrue(
              message.contains("'"
                  + KEY
                  + "lock-time' is 300000, a number without a unit. Spring Boot reads such a number as milliseconds "
                  + "and Quarkus as seconds, so VanillaBP reads neither. Write an ISO-8601 duration: 'PT5M' if "
                  + "you meant 300000 milliseconds, or 'PT83H20M' if you meant 300000 seconds."),
              message);
          // Spring Boot's own simple form is not taken either, so the docs show one form only
          Assertions.assertTrue(
              message.contains("'"
                  + KEY
                  + "wait-time' is '5s'. Write it as an ISO-8601 duration: 'PT5S'."),
              message);

        });

  }

  @Test
  @DisplayName("more job threads than connections in Spring Boot's HikariCP pool are warned about")
  public void moreThreadsThanConnectionsAreWarnedAbout(
      final CapturedOutput output) {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-job-executor-pool;DB_CLOSE_DELAY=-1",
            "spring.datasource.hikari.maximum-pool-size=6",
            KEY
                + "max-pool-size=8")
        .run(context -> {

          Assertions.assertNull(context.getStartupFailure(), "a warning does not end the start");
          Assertions.assertTrue(
              output
                  .getAllOfThisTest()
                  .contains("Camunda 7 adapter 'c7': '"
                      + KEY
                      + "max-pool-size' is 8, but the datasource of the engine opens at most 6 connections."),
              output::getAllOfThisTest);

        });

  }

  @Test
  @DisplayName("a pool whose size cannot be read gets no warning")
  public void aPoolWhoseSizeCannotBeReadGetsNoWarning(
      final CapturedOutput output) {

    this.contextRunner
        .withBean(
            DataSource.class,
            () -> new SimpleDriverDataSource(new org.h2.Driver(), "jdbc:h2:mem:c7-job-executor-no-pool;DB_CLOSE_DELAY=-1"))
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            KEY
                + "max-pool-size=500")
        .run(context -> {

          Assertions.assertNull(context.getStartupFailure(), "context should start");
          Assertions.assertFalse(
              output
                  .getAllOfThisTest()
                  .contains("but the datasource of the engine opens at most"),
              output::getAllOfThisTest);

        });

  }

  @Test
  @DisplayName("a value of the wrong type ends the start and names the key")
  public void aValueOfTheWrongTypeEndsTheStart() {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-job-executor-type;DB_CLOSE_DELAY=-1",
            KEY
                + "max-jobs-per-acquisition=three")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          var failure = context.getStartupFailure();
          final var messages = new StringBuilder();
          while (failure != null) {
            messages
                .append(failure.getMessage())
                .append('\n');
            failure = failure.getCause();
          }
          Assertions.assertTrue(messages.toString().contains(KEY
              + "max-jobs-per-acquisition"), messages::toString);

        });

  }

}
