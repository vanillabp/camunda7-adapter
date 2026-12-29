package io.vanillabp.camunda7.quarkus.unknownkeys;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Properties;
import java.util.Set;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.maven.dependency.Dependency;
import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.camunda7.engine.Camunda7ConfigurationKeys;
import io.vanillabp.camunda7.quarkus.sample.TestAggregate;
import io.vanillabp.camunda7.quarkus.sample.TestAggregatePersistence;
import io.vanillabp.camunda7.quarkus.sample.TestWorkflowService;
import io.vanillabp.integration.adapter.spi.AdapterConfigurationKeys;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

/**
 * An application with a second adapter id of another type, as in a migration from Camunda 7 to
 * another BPMS. The mapping of this adapter knows its keys below every adapter id, so a key of
 * this adapter below the other id passes the check for unknown keys. Nothing reads it there, so
 * the platform ends the start, on all four levels in one message. A third type reads the same
 * keys, as a fork of Camunda 7 does, and that changes nothing. A key of the platform below the
 * same id is left alone.
 * <p>
 * The other adapter is the platform's BPMS double, of type <code>dummy</code>. It is added to
 * this test only. Quarkus wants every adapter extension it finds to be configured, so on the
 * classpath of the module it would end the start of every other test.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7KeysBelowAnotherAdapterTypeEndTheStartTest {

  private static final String AT_THE_ADAPTER = "vanillabp.adapters.other.table-prefix";

  private static final String AT_THE_WORKFLOW_MODULE = "vanillabp.workflow-modules.c7-test.adapters.other.tenant-id";

  private static final String AT_THE_WORKFLOW = "vanillabp.workflow-modules.c7-test.workflows.TestProcess.adapters.other.serialization-format";

  private static final String AT_THE_TASK = "vanillabp.workflow-modules.c7-test.workflows.TestProcess.tasks.ServiceTask_1.adapters.other.allow-listeners";

  private static final String OF_THE_PLATFORM = "vanillabp.adapters.other.name-clash-avoidance";

  /** Names the keys of a third type, which reads what this adapter reads. */
  @ApplicationScoped
  public static class ASibling {

    @Produces
    @Singleton
    public AdapterConfigurationKeys keysOfTheSibling() {

      return AdapterConfigurationKeys.of("sibling", Camunda7ConfigurationKeys.with(Set.of()).getKeyPatterns());

    }

  }

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(ASibling.class)
          .addClass(TestAggregate.class)
          .addClass(TestAggregatePersistence.class)
          .addClass(TestWorkflowService.class)
          .addAsResource("keys-below-another-adapter-type/application.yaml", "application.yaml")
          .addAsResource("c7-test/processes/test-process.bpmn", "c7-test/processes/test-process.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"))
      .setForcedDependencies(List.of(Dependency.of("io.vanillabp", "bpms-double-quarkus", platformVersion())))
      .overrideConfigKey(OF_THE_PLATFORM, "by-adapter")
      .overrideConfigKey(AT_THE_ADAPTER, "OTHER_")
      .overrideConfigKey(AT_THE_WORKFLOW_MODULE, "other-tenant")
      .overrideConfigKey(AT_THE_WORKFLOW, "application/json")
      .overrideConfigKey(AT_THE_TASK, "true")
      .assertException(throwable -> {
        final var message = UnknownKeyFailure.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("These 4 keys stand below an adapter id"),
            () -> "expected the guiding startup failure but got:\n"
                + message);
        for (final var key : List.of(AT_THE_ADAPTER, AT_THE_WORKFLOW_MODULE, AT_THE_WORKFLOW, AT_THE_TASK)) {
          Assertions.assertTrue(message.contains(key), message);
        }
        Assertions.assertTrue(
            message.contains("Adapter 'other' has the type 'dummy', and that type does not read 'table-prefix' there."),
            message);
        Assertions.assertTrue(message.contains("only an adapter of type 'camunda7' or 'sibling' reads it."), message);
        Assertions.assertTrue(message.contains("Write it below 'c7', or remove it."), message);
        Assertions.assertFalse(message.contains(OF_THE_PLATFORM), message);
      });

  /**
   * The version of the platform this module is built against, which is the version of its BPMS
   * double as well.
   */
  private static String platformVersion() {

    final var properties = new Properties();
    try (var file = QuarkusExtensionTest.class
        .getClassLoader()
        .getResourceAsStream("META-INF/maven/io.vanillabp/vanillabp-quarkus-integration/pom.properties")) {
      if (file == null) {
        throw new IllegalStateException("The platform's vanillabp-quarkus-integration is not on the classpath");
      }
      properties.load(file);
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }
    return properties.getProperty("version");

  }

  @Test
  public void keysBelowAnotherAdapterTypeEndTheStart() {
    // never runs, because the start fails as expected
  }

}
