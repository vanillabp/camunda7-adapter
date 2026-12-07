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
 * A history time to live with a part of a day ends the start on Quarkus, because the engine keeps
 * history for whole days only. The message names the two whole days next to it.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7HistoryTimeToLivePartOfADayTest {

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
      .overrideConfigKey(KEY, "PT36H")
      .assertException(throwable -> {
        final var message = Camunda7BootFailure.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + KEY
                + "' is 'PT36H'. The engine keeps history for whole days only, not for hours, minutes or "
                + "seconds. Write 'P1D' or 'P2D'."),
            () -> "expected the guiding startup failure but got:\n"
                + message);
      });

  @Test
  public void aPartOfADayEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
