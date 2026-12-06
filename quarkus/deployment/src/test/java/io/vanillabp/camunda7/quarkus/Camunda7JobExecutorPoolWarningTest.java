package io.vanillabp.camunda7.quarkus;

import java.util.List;
import java.util.logging.LogRecord;
import java.util.regex.Matcher;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.camunda7.quarkus.sample.TestAggregate;
import io.vanillabp.camunda7.quarkus.sample.TestAggregatePersistence;
import io.vanillabp.camunda7.quarkus.sample.TestWorkflowService;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A job executor with more threads than Agroal opens connections for the engine's datasource
 * gets a warning at the start on Quarkus. The start goes on. A pool whose size cannot be read is
 * {@code Camunda7QuarkusEngineHolderPoolSizeTest}.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7JobExecutorPoolWarningTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(TestAggregate.class)
          .addClass(TestAggregatePersistence.class)
          .addClass(TestWorkflowService.class)
          .addAsResource("job-executor-keys/defaults.yaml", "application.yaml")
          .addAsResource("c7-test/processes/test-process.bpmn", "c7-test/processes/test-process.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"))
      .overrideConfigKey("quarkus.datasource.jdbc.max-size", "6")
      .overrideConfigKey("vanillabp.adapters.c7.job-executor.max-pool-size", "8")
      .setLogRecordPredicate(record -> record
          .getLoggerName()
          .startsWith("io.vanillabp"))
      .assertLogRecords(Camunda7JobExecutorPoolWarningTest::theStartWarnsAboutThePool);

  private static void theStartWarnsAboutThePool(
      final List<LogRecord> records) {

    final var log = String.join("\n", records
        .stream()
        .map(Camunda7JobExecutorPoolWarningTest::textOf)
        .toList());
    Assertions.assertTrue(
        log.contains("Camunda 7 adapter 'c7': 'vanillabp.adapters.c7.job-executor.max-pool-size' is 8, but the "
            + "datasource of the engine opens at most 6 connections."),
        () -> "expected the warning about the pool but the boot wrote:\n"
            + log);

  }

  /** What a record says, with the parameters of its SLF4J pattern filled in. */
  private static String textOf(
      final LogRecord record) {

    var text = String.valueOf(record.getMessage());
    final var parameters = record.getParameters();
    if (parameters != null) {
      for (final var parameter : parameters) {
        text = text.replaceFirst("\\{}", Matcher.quoteReplacement(String.valueOf(parameter)));
      }
    }
    return text;

  }

  @Test
  public void theStartGoesOnWithAWarning() {
    // the assertions happen on the records of the boot (assertLogRecords above)
  }

}
