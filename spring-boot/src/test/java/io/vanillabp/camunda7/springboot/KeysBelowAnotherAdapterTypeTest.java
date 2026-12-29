package io.vanillabp.camunda7.springboot;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.vanillabp.camunda7.engine.Camunda7ConfigurationKeys;
import io.vanillabp.camunda7.springboot.processservice.Camunda7ProcessServiceConfiguration;
import io.vanillabp.integration.adapter.AdapterConfigurationBase;
import io.vanillabp.integration.adapter.spi.AdapterConfigurationKeys;
import io.vanillabp.integration.processservice.SpringBootMigrationAdapterAutoConfiguration;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.workflowmodule.WorkflowModuleAutoConfiguration;

/**
 * An application with adapters of three types, as in a migration from Camunda 7 to another BPMS with
 * a fork of Camunda 7 in between. This adapter is the real one. The other two types are announced by
 * the test, together with the keys they read. The type <code>sibling</code> reads the keys of this
 * adapter as well, like a fork does. The type <code>other</code> shares only the tenant.
 * <p>
 * The overlay of this adapter binds its keys below every adapter id, so they count as read there.
 * The platform ends the start for the ones which the type of the id does not read, on all four
 * levels in one message, and it does so although <code>sibling</code> reads them.
 */
@ExtendWith(SuppressOutputExtension.class)
public class KeysBelowAnotherAdapterTypeTest {

  private static final String AT_THE_ADAPTER = "vanillabp.adapters.other.table-prefix";

  private static final String AT_THE_WORKFLOW_MODULE = "vanillabp.workflow-modules.c7-smoke-test.adapters.other.allow-listeners";

  private static final String AT_THE_WORKFLOW = "vanillabp.workflow-modules.c7-smoke-test.workflows.TestProcess.adapters.other.serialization-format";

  private static final String AT_THE_TASK = "vanillabp.workflow-modules.c7-smoke-test.workflows.TestProcess.tasks.ServiceTask_1.adapters.other.allow-listeners";

  private static final String OF_BOTH = "vanillabp.workflow-modules.c7-smoke-test.adapters.other.tenant-id";

  private static final String OF_THE_SIBLING = "vanillabp.adapters.sibling.table-prefix";

  private static final String OF_THE_PLATFORM = "vanillabp.adapters.other.name-clash-avoidance";

  /**
   * Announces the two other adapter types and the keys they read, the way every adapter does.
   */
  @Configuration
  static class OtherAdapterTypes {

    @Bean
    AdapterConfigurationBase otherAdapterConfiguration() {

      return announcing("other");

    }

    @Bean
    AdapterConfigurationBase siblingAdapterConfiguration() {

      return announcing("sibling");

    }

    @Bean
    AdapterConfigurationKeys keysOfTheOther() {

      return AdapterConfigurationKeys.of("other", AdapterConfigurationKeys.atAWorkflowModule("tenant-id"));

    }

    @Bean
    AdapterConfigurationKeys keysOfTheSibling() {

      return AdapterConfigurationKeys.of("sibling", Camunda7ConfigurationKeys.with(Set.of()).getKeyPatterns());

    }

    private static AdapterConfigurationBase announcing(
        final String adapterType) {

      return new AdapterConfigurationBase() {

        @Override
        public String getAdapterType() {
          return adapterType;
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
            "vanillabp.adapters.sibling.type=sibling",
            "vanillabp.prioritized-adapters=camunda7,sibling,other",
            OF_THE_SIBLING
                + "=SIBLING_",
            OF_BOTH
                + "=a-tenant",
            OF_THE_PLATFORM
                + "=by-adapter")
        .withPropertyValues(properties)
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withUserConfiguration(OtherAdapterTypes.class)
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
            + "=true",
        AT_THE_WORKFLOW
            + "=application/json",
        AT_THE_TASK
            + "=true")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = messagesOf(context.getStartupFailure());
          Assertions.assertTrue(message.contains("These 4 keys stand below an adapter id"), message);
          for (final var key : List.of(AT_THE_ADAPTER, AT_THE_WORKFLOW_MODULE, AT_THE_WORKFLOW, AT_THE_TASK)) {
            Assertions.assertTrue(message.contains(key), message);
          }
          Assertions.assertTrue(
              message
                  .contains("Adapter 'other' has the type 'other', and that type does not read 'table-prefix' there."),
              message);
          Assertions.assertTrue(
              message.contains("only an adapter of type 'camunda7' or 'sibling' reads it."),
              message);
          for (final var key : List.of(OF_THE_PLATFORM, OF_THE_SIBLING, OF_BOTH)) {
            Assertions.assertFalse(message.contains(key), message);
          }

        });

  }

  @Test
  @DisplayName("Keys of the platform, and keys which the type of the id reads as well, do not end the start")
  public void keysTheOtherTypesReadStart() {

    application("camunda7-platform-keys-below-another-type").run(context -> {

      Assertions.assertNull(context.getStartupFailure(), () -> messagesOf(context.getStartupFailure()));

    });

  }

}
