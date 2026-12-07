package io.vanillabp.camunda7.quarkus;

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
 * A history time to live written as a number without a unit ends the start on Quarkus, although the
 * engine would read it as days. The message shows the ISO-8601 form to write instead.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7HistoryTimeToLiveWithoutUnitTest {

  private static final String KEY = "vanillabp.adapters.c7.history-time-to-live";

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
      .overrideConfigKey(KEY, "30")
      .assertException(throwable -> {
        final var message = Camunda7BootFailure.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + KEY
                + "' is 30, a number without a unit. The engine would read it as days, but VanillaBP reads "
                + "ISO-8601 durations only. Write 'P30D'."),
            () -> "expected the guiding startup failure but got:\n"
                + message);
      });

  @Test
  public void aNumberWithoutAUnitEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
