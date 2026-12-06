package io.vanillabp.camunda7.quarkus.unknownkeys;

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
 * A typo in the section of a Camunda 7 adapter ends the start. No mapping knows the key, and
 * since the adapter has no build-time mapping of the prefix <code>vanillabp</code> any more,
 * Quarkus checks every key below it.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7TypoInTheAdapterSectionEndsTheStartTest {

  private static final String TYPO = "vanillabp.adapters.c7.tabel-prefix";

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
      .overrideConfigKey(TYPO, "ACT_")
      .assertException(throwable -> {
        final var message = UnknownKeyFailure.messagesOf(throwable);
        Assertions.assertTrue(message.contains(TYPO), () -> "expected the typo to end the start but got:\n"
            + message);
        Assertions.assertTrue(message.contains("does not map to any root"), message);
      });

  @Test
  public void aTypoInTheAdapterSectionEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
