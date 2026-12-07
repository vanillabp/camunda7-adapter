package io.vanillabp.camunda7.springboot.it;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import io.vanillabp.camunda7.springboot.Camunda7AdapterConfiguration;
import io.vanillabp.camunda7.springboot.engine.Camunda7EngineHolder;
import io.vanillabp.camunda7.springboot.processservice.Camunda7ProcessServiceConfiguration;
import io.vanillabp.integration.processservice.SpringBootMigrationAdapterAutoConfiguration;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.workflowmodule.WorkflowModuleAutoConfiguration;

/**
 * The key <code>vanillabp.adapters.&lt;id&gt;.history-time-to-live</code> on a booted Spring Boot
 * application: a duration of whole days reaches the engine in the form it reads, and a number
 * without a unit or a part of a day ends the start. The check itself is
 * {@code Camunda7HistoryTimeToLiveTest} in the core.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7HistoryTimeToLiveTest {

  private static final String KEY = "vanillabp.adapters.c7.history-time-to-live";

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

  private static String rootMessageOf(
      final Throwable failure) {

    var cause = failure;
    while (cause.getCause() != null) {
      cause = cause.getCause();
    }
    return cause.getMessage();

  }

  @Test
  @DisplayName("whole days written in hours reach the engine as days")
  public void wholeDaysReachTheEngineAsDays() {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-history-time-to-live-days;DB_CLOSE_DELAY=-1",
            KEY
                + "=PT48H")
        .run(context -> {

          Assertions.assertNull(context.getStartupFailure(), "context should start");
          final var configuration = (ProcessEngineConfigurationImpl) context
              .getBean(Camunda7EngineHolder.class)
              .getProcessEngine()
              .getProcessEngineConfiguration();
          Assertions.assertEquals("P2D", configuration.getHistoryTimeToLive());

        });

  }

  @Test
  @DisplayName("a number without a unit ends the start, although the engine would read it as days")
  public void aNumberWithoutAUnitEndsTheStart() {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-history-time-to-live-number;DB_CLOSE_DELAY=-1",
            KEY
                + "=30")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = rootMessageOf(context.getStartupFailure());
          Assertions.assertTrue(
              message.contains("'"
                  + KEY
                  + "' is 30, a number without a unit. The engine would read it as days, but VanillaBP reads "
                  + "ISO-8601 durations only. Write 'P30D'."),
              message);

        });

  }

  @Test
  @DisplayName("a part of a day ends the start, because the engine counts whole days")
  public void aPartOfADayEndsTheStart() {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-history-time-to-live-hours;DB_CLOSE_DELAY=-1",
            KEY
                + "=PT36H")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = rootMessageOf(context.getStartupFailure());
          Assertions.assertTrue(
              message.contains("'"
                  + KEY
                  + "' is 'PT36H'. The engine keeps history for whole days only, not for hours, minutes or "
                  + "seconds. Write 'P1D' or 'P2D'."),
              message);

        });

  }

}
