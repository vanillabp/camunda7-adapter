package io.vanillabp.camunda7.springboot;

import java.util.List;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.vanillabp.camunda7.springboot.processservice.Camunda7ProcessServiceConfiguration;
import io.vanillabp.integration.adapter.AdapterConfigurationBase;
import io.vanillabp.integration.processservice.SpringBootMigrationAdapterAutoConfiguration;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.workflowmodule.WorkflowModuleAutoConfiguration;

/**
 * An application with a second adapter id of another type, as in a migration from Camunda 7 to
 * another BPMS. The overlay of this adapter binds its keys below every adapter id, so the
 * platform counts a key of this adapter below the other id as read. Nothing reads it there, so
 * the adapter ends the start, on all four levels in one message. A key of the platform below the
 * same id is left alone. The other type is announced by a configuration class of the test, which
 * is all the platform asks of an adapter to know its type.
 */
@ExtendWith(SuppressOutputExtension.class)
public class KeysBelowAnotherAdapterTypeTest {

  private static final String AT_THE_ADAPTER = "vanillabp.adapters.other.table-prefix";

  private static final String AT_THE_WORKFLOW_MODULE = "vanillabp.workflow-modules.c7-smoke-test.adapters.other.tenant-id";

  private static final String AT_THE_WORKFLOW = "vanillabp.workflow-modules.c7-smoke-test.workflows.TestProcess.adapters.other.serialization-format";

  private static final String AT_THE_TASK = "vanillabp.workflow-modules.c7-smoke-test.workflows.TestProcess.tasks.ServiceTask_1.adapters.other.allow-listeners";

  private static final String OF_THE_PLATFORM = "vanillabp.adapters.other.name-clash-avoidance";

  /**
   * Announces an adapter of the type <code>other</code>, the way every adapter does.
   */
  @Configuration
  static class OtherAdapterType {

    @Bean
    AdapterConfigurationBase otherAdapterConfiguration() {

      return new AdapterConfigurationBase() {

        @Override
        public String getAdapterType() {
          return "other";
        }

      };

    }

  }

  private static ApplicationContextRunner application(
      final String database,
      final String... properties) {

    return new ApplicationContextRunner()
        .withPropertyValues(
            "spring.config.location=classpath:empty-adapter-section/application.yaml",
            "spring.datasource.url=jdbc:h2:mem:%s;DB_CLOSE_DELAY=-1".formatted(database),
            "vanillabp.adapters.other.type=other",
            "vanillabp.prioritized-adapters=camunda7,other",
            OF_THE_PLATFORM
                + "=by-adapter")
        .withPropertyValues(properties)
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(OtherAdapterType.class)
        .withConfiguration(
            AutoConfigurations.of(
                org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration.class,
                org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration.class,
                Camunda7AdapterConfiguration.class,
                Camunda7ProcessServiceConfiguration.class,
                WorkflowModuleAutoConfiguration.class,
                SpringBootMigrationAdapterAutoConfiguration.class));

  }

  private static String messagesOf(
      final Throwable failure) {

    var cause = failure;
    final var messages = new StringBuilder();
    while (cause != null) {
      messages
          .append(cause.getMessage())
          .append('\n');
      cause = cause.getCause();
    }
    return messages.toString();

  }

  @Test
  @DisplayName("Keys of this adapter below an id of another type end the start, on all four levels")
  public void keysBelowAnotherTypeEndTheStart() {

    application(
        "camunda7-keys-below-another-type",
        AT_THE_ADAPTER
            + "=OTHER_",
        AT_THE_WORKFLOW_MODULE
            + "=other-tenant",
        AT_THE_WORKFLOW
            + "=application/json",
        AT_THE_TASK
            + "=true")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = messagesOf(context.getStartupFailure());
          Assertions.assertTrue(message.contains("These keys are read only below a Camunda 7 adapter id:"), message);
          for (final var key : List.of(AT_THE_ADAPTER, AT_THE_WORKFLOW_MODULE, AT_THE_WORKFLOW, AT_THE_TASK)) {
            Assertions.assertTrue(
                message.contains("'%s': adapter 'other' is no Camunda 7 adapter, so nothing reads this key."
                    .formatted(key)),
                message);
          }
          Assertions.assertFalse(message.contains(OF_THE_PLATFORM), message);
          Assertions.assertTrue(
              message.contains("Write each of them below a Camunda 7 adapter id (camunda7), or remove it."),
              message);

        });

  }

  @Test
  @DisplayName("Keys of the platform below an id of another type do not end the start")
  public void keysOfThePlatformBelowAnotherTypeStart() {

    application("camunda7-platform-keys-below-another-type").run(context -> {

      Assertions.assertNull(context.getStartupFailure(), () -> messagesOf(context.getStartupFailure()));

    });

  }

}
