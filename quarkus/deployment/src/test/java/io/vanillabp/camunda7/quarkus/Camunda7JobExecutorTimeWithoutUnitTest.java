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
 * A time below <code>vanillabp.adapters.&lt;id&gt;.job-executor</code> written as a number without a
 * unit ends the start on Quarkus, although Quarkus would read it as seconds. The message shows the
 * ISO-8601 form the developer probably meant.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7JobExecutorTimeWithoutUnitTest {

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
          + "lock-time", "300000")
      .overrideConfigKey(KEY
          + "wait-time", "5s")
      .assertException(throwable -> {
        final var message = Camunda7BootFailure.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + KEY
                + "lock-time' is 300000, a number without a unit. Spring Boot reads such a number as milliseconds "
                + "and Quarkus as seconds, so VanillaBP reads neither. Write an ISO-8601 duration: 'PT5M' if "
                + "you meant 300000 milliseconds, or 'PT83H20M' if you meant 300000 seconds."),
            () -> "expected the guiding startup failure but got:\n"
                + message);
        Assertions.assertTrue(
            message.contains("'"
                + KEY
                + "wait-time' is '5s'. Write it as an ISO-8601 duration: 'PT5S'."),
            message);
      });

  @Test
  public void aTimeWithoutAUnitEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
