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
import io.vanillabp.camunda7.wiring.SuspendedProcessDefinitions;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The emergency exit for suspended process definitions, written into the configuration of the
 * application. The overlay maps the key, so the check for unknown keys lets it pass, and the
 * value would change nothing. So the adapter ends the start and says how to set the switch.
 * The test writes the key into the <code>application.properties</code> of the application.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7EmergencyExitAsConfigurationEndsTheStartTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(TestAggregate.class)
          .addClass(TestAggregatePersistence.class)
          .addClass(TestWorkflowService.class)
          .addAsResource("emergency-exit/application.yaml", "application.yaml")
          .addAsResource("c7-test/processes/test-process.bpmn", "c7-test/processes/test-process.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"))
      .overrideConfigKey(SuspendedProcessDefinitions.IGNORE_PROPERTY, "true")
      .assertException(throwable -> {
        final var message = Camunda7BootFailure.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'%s' is written in a place where it does nothing"
                .formatted(SuspendedProcessDefinitions.IGNORE_PROPERTY)),
            () -> "expected the guiding startup failure but got:\n"
                + message);
        Assertions.assertTrue(message.contains("application.properties"), message);
        Assertions.assertTrue(message.contains("-D%s=true".formatted(SuspendedProcessDefinitions.IGNORE_PROPERTY)),
            message);
        Assertions.assertTrue(message.contains(SuspendedProcessDefinitions.IGNORE_ENVIRONMENT_VARIABLE), message);
      });

  @Test
  public void theSwitchWrittenAsConfigurationEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
