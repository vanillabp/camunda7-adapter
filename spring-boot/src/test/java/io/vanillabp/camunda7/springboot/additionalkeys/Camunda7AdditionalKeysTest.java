package io.vanillabp.camunda7.springboot.additionalkeys;

import java.io.IOException;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import io.vanillabp.camunda7.engine.Camunda7AdditionalKeys;
import io.vanillabp.camunda7.springboot.Camunda7AdapterConfiguration;
import io.vanillabp.camunda7.springboot.engine.Camunda7EngineHolder;
import io.vanillabp.camunda7.springboot.processservice.Camunda7ProcessServiceConfiguration;
import io.vanillabp.integration.processservice.SpringBootMigrationAdapterAutoConfiguration;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.test.utils.springboot.SpringBootTestApplication;
import io.vanillabp.integration.workflowmodule.WorkflowModuleAutoConfiguration;

/**
 * A key a fork adds in files of its own, on a booted Spring Boot application. The fork's class is
 * {@link Camunda7ExclusiveAcquisitionKeys} here, and its line in <code>META-INF/services</code> is
 * written by the test: the value reaches the engine, a wrong value ends the start with its message,
 * and a key next to it which nobody declares still ends the start. A key of the engine's starter
 * which the fork's key replaces ends the start with a hint which names the fork's key.
 * <p>
 * The test writes the line in <code>META-INF/services</code> itself, with a file name taken from
 * the class. A file in the test resources would keep its name in a fork, while the sync renames
 * the class it names, so the fork would no longer find it.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7AdditionalKeysTest {

  private static final String KEY = "vanillabp.adapters.c7."
      + Camunda7ExclusiveAcquisitionKeys.ACQUIRE_EXCLUSIVE;

  private static ApplicationContextRunner contextRunnerOf(
      final SpringBootTestApplication application) {

    return application
        .contextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withConfiguration(
            AutoConfigurations.of(
                org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration.class,
                org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration.class,
                Camunda7AdapterConfiguration.class,
                Camunda7ProcessServiceConfiguration.class,
                WorkflowModuleAutoConfiguration.class,
                SpringBootMigrationAdapterAutoConfiguration.class));

  }

  /** An application whose class path names the fork's class as an implementation. */
  private static SpringBootTestApplication withTheForksKey() throws IOException {

    return SpringBootTestApplication
        .builder()
        .addResource(
            "META-INF/services/"
                + Camunda7AdditionalKeys.class.getName(),
            Camunda7ExclusiveAcquisitionKeys.class.getName())
        .build();

  }

  /** An application whose class path names two forks' classes which replace the same old keys. */
  private static SpringBootTestApplication withTwoKeysReplacingTheSameKey() throws IOException {

    return SpringBootTestApplication
        .builder()
        .addResource(
            "META-INF/services/"
                + Camunda7AdditionalKeys.class.getName(),
            Camunda7ExclusiveAcquisitionKeys.class.getName()
                + "\n"
                + Camunda7CompetingAcquisitionKeys.class.getName())
        .build();

  }

  private static String messagesOf(
      final Throwable failure) {

    final var messages = new StringBuilder();
    for (var cause = failure; cause != null; cause = cause.getCause()) {
      messages
          .append(cause.getMessage())
          .append('\n');
    }
    return messages.toString();

  }

  @Test
  @DisplayName("the value of a fork's key reaches the engine")
  public void theValueReachesTheEngine() throws IOException {

    try (var application = withTheForksKey()) {
      contextRunnerOf(application)
          .withPropertyValues(
              "spring.config.location=classpath:application.yaml",
              "spring.datasource.url=jdbc:h2:mem:c7-additional-keys;DB_CLOSE_DELAY=-1",
              KEY
                  + "=true")
          .run(context -> {

            Assertions.assertNull(context.getStartupFailure(), "context should start");
            final var configuration = (ProcessEngineConfigurationImpl) context
                .getBean(Camunda7EngineHolder.class)
                .getProcessEngine()
                .getProcessEngineConfiguration();
            Assertions.assertTrue(configuration.isJobExecutorAcquireExclusiveOverProcessHierarchies());

          });
    }

  }

  @Test
  @DisplayName("a wrong value of a fork's key ends the start and says what to write")
  public void aWrongValueEndsTheStart() throws IOException {

    try (var application = withTheForksKey()) {
      contextRunnerOf(application)
          .withPropertyValues(
              "spring.config.location=classpath:application.yaml",
              "spring.datasource.url=jdbc:h2:mem:c7-additional-keys-wrong;DB_CLOSE_DELAY=-1",
              KEY
                  + "=maybe")
          .run(context -> {

            Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
            final var message = messagesOf(context.getStartupFailure());
            Assertions.assertTrue(message.contains("'"
                + KEY
                + "' is 'maybe'. Write true or false."), message);

          });
    }

  }

  @Test
  @DisplayName("a key next to the fork's key which nobody declares still ends the start")
  public void anUndeclaredKeyStillEndsTheStart() throws IOException {

    final var typo = KEY
        + "-typo";
    try (var application = withTheForksKey()) {
      contextRunnerOf(application)
          .withPropertyValues(
              "spring.config.location=classpath:application.yaml",
              "spring.datasource.url=jdbc:h2:mem:c7-additional-keys-typo;DB_CLOSE_DELAY=-1",
              KEY
                  + "=true",
              typo
                  + "=true")
          .run(context -> {

            Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
            final var message = messagesOf(context.getStartupFailure());
            Assertions.assertTrue(message.contains(typo), message);
            Assertions.assertFalse(message.contains("'"
                + KEY
                + "'"), message);

          });
    }

  }

  @Test
  @DisplayName("without the fork's class on the class path its key is unknown and ends the start")
  public void withoutTheForkTheKeyEndsTheStart() {

    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withConfiguration(
            AutoConfigurations.of(
                org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration.class,
                org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration.class,
                Camunda7AdapterConfiguration.class,
                Camunda7ProcessServiceConfiguration.class,
                WorkflowModuleAutoConfiguration.class,
                SpringBootMigrationAdapterAutoConfiguration.class))
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-additional-keys-none;DB_CLOSE_DELAY=-1",
            KEY
                + "=true")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          Assertions.assertTrue(messagesOf(context.getStartupFailure()).contains(KEY));

        });

  }

  @Test
  @DisplayName("a starter key which the fork's key replaces ends the start and names the fork's key")
  public void aReplacedStarterKeyNamesTheForksKey() throws IOException {

    final var replaced = "camunda.bpm."
        + Camunda7ExclusiveAcquisitionKeys.REPLACED_STARTER_KEY;
    try (var application = withTheForksKey()) {
      contextRunnerOf(application)
          .withPropertyValues(
              "spring.config.location=classpath:application.yaml",
              "spring.datasource.url=jdbc:h2:mem:c7-additional-keys-replaced;DB_CLOSE_DELAY=-1",
              replaced
                  + "=true")
          .run(context -> {

            Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
            final var message = messagesOf(context.getStartupFailure());
            Assertions.assertTrue(message.contains("'"
                + replaced
                + "': Write '"
                + KEY
                + "' instead."), message);

          });
    }

  }

  @Test
  @DisplayName("without the fork's class on the class path a replaced starter key is one nobody reads")
  public void withoutTheForkAReplacedStarterKeyIsUnknown() {

    final var replaced = "camunda.bpm."
        + Camunda7ExclusiveAcquisitionKeys.REPLACED_STARTER_KEY;
    new ApplicationContextRunner()
        .withInitializer(new ConfigDataApplicationContextInitializer())
        .withConfiguration(
            AutoConfigurations.of(
                org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration.class,
                org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration.class,
                Camunda7AdapterConfiguration.class,
                Camunda7ProcessServiceConfiguration.class,
                WorkflowModuleAutoConfiguration.class,
                SpringBootMigrationAdapterAutoConfiguration.class))
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:c7-additional-keys-replaced-none;DB_CLOSE_DELAY=-1",
            replaced
                + "=true")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = messagesOf(context.getStartupFailure());
          Assertions.assertTrue(message.contains("'"
              + replaced
              + "': Nothing in VanillaBP 2 reads this key."), message);
          Assertions.assertFalse(message.contains("'"
              + replaced
              + "': Write '"
              + KEY
              + "' instead."), message);

        });

  }

  @Test
  @DisplayName("two forks' keys which replace the same old key end the start")
  public void twoKeysReplacingTheSameKeyEndTheStart() throws IOException {

    try (var application = withTwoKeysReplacingTheSameKey()) {
      contextRunnerOf(application)
          .withPropertyValues(
              "spring.config.location=classpath:application.yaml",
              "spring.datasource.url=jdbc:h2:mem:c7-additional-keys-replaced-twice;DB_CLOSE_DELAY=-1")
          .run(context -> {

            Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
            final var message = messagesOf(context.getStartupFailure());
            Assertions.assertTrue(message.contains("The starter key '"
                + Camunda7ExclusiveAcquisitionKeys.REPLACED_STARTER_KEY
                + "' is replaced by '"
                + Camunda7CompetingAcquisitionKeys.COMPETING
                + "' of "
                + Camunda7CompetingAcquisitionKeys.class.getName()
                + " and by '"
                + Camunda7ExclusiveAcquisitionKeys.ACQUIRE_EXCLUSIVE
                + "' of "
                + Camunda7ExclusiveAcquisitionKeys.class.getName()
                + ". Let only one of them replace it."), message);

          });
    }

  }

}
