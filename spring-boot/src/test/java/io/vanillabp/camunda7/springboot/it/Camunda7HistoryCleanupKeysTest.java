package io.vanillabp.camunda7.springboot.it;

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
import io.vanillabp.integration.test.utils.CapturedOutput;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.workflowmodule.WorkflowModuleAutoConfiguration;

/**
 * The keys <code>vanillabp.adapters.&lt;id&gt;.history-cleanup.*</code> on a booted Spring Boot
 * application. With a window the engine has its cleanup job, and without one the start says that
 * nothing is deleted. Which values are refused is {@code Camunda7HistoryCleanupTest} in the core.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7HistoryCleanupKeysTest {

  private static final String PREFIX = "vanillabp.adapters.c7.history-cleanup.";

  private static final String NOTHING_DELETES_IT = "but nothing deletes it when that time is over";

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
  @DisplayName("With a window the engine schedules its cleanup jobs")
  public void aWindowSchedulesTheCleanup(
      final CapturedOutput output) {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-history-cleanup-window;DB_CLOSE_DELAY=-1",
            PREFIX
                + "window-start=22:00",
            PREFIX
                + "window-end=05:00",
            PREFIX
                + "degree-of-parallelism=2")
        .run(context -> {

          Assertions.assertNull(context.getStartupFailure(), "context should start");
          Assertions.assertEquals(
              2,
              context
                  .getBean(Camunda7EngineHolder.class)
                  .getProcessEngine()
                  .getHistoryService()
                  .findHistoryCleanupJobs()
                  .size());
          Assertions.assertFalse(output.getAllOfThisTest().contains(NOTHING_DELETES_IT));

        });

  }

  @Test
  @DisplayName("Without a window there is no cleanup job, and the start says that the time to live has no effect")
  public void withoutAWindowTheStartSaysThatNothingIsDeleted(
      final CapturedOutput output) {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-history-cleanup-none;DB_CLOSE_DELAY=-1")
        .run(context -> {

          Assertions.assertNull(context.getStartupFailure(), "context should start");
          Assertions.assertTrue(
              context
                  .getBean(Camunda7EngineHolder.class)
                  .getProcessEngine()
                  .getHistoryService()
                  .findHistoryCleanupJobs()
                  .isEmpty());
          Assertions.assertTrue(output.getAllOfThisTest().contains(NOTHING_DELETES_IT));

        });

  }

  @Test
  @DisplayName("Half a window ends the start and names the missing key")
  public void halfAWindowEndsTheStart() {

    this.contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-history-cleanup-half;DB_CLOSE_DELAY=-1",
            PREFIX
                + "window-start=22:00")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = rootMessageOf(context.getStartupFailure());
          Assertions.assertTrue(message.contains("'"
              + PREFIX
              + "window-end' is not"), message);

        });

  }

}
