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
 * A wrong value below <code>vanillabp.adapters.&lt;id&gt;.job-executor</code> ends the start on
 * Quarkus, with the same message as on Spring Boot. It names each wrong value and what to write.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7JobExecutorWrongValueTest {

  private static final String KEY = "vanillabp.adapters.c7.job-executor.";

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
      .overrideConfigKey(KEY
          + "core-pool-size", "8")
      .overrideConfigKey(KEY
          + "max-pool-size", "4")
      .overrideConfigKey(KEY
          + "priority-range-min", "1")
      .assertException(throwable -> {
        final var message = Camunda7BootFailure.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + KEY
                + "max-pool-size' is 4, which is less than 'core-pool-size' (8)."),
            () -> "expected the guiding startup failure but got:\n"
                + message);
        Assertions.assertTrue(
            message.contains("Add '"
                + KEY
                + "acquire-by-priority: true', or remove the range."),
            message);
      });

  @Test
  public void aWrongValueEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
