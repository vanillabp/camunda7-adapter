package io.vanillabp.camunda7.quarkus.additionalkeys;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;

import io.vanillabp.camunda7.engine.Camunda7AdditionalKeys;
import io.vanillabp.camunda7.quarkus.sample.TestAggregate;
import io.vanillabp.camunda7.quarkus.sample.TestAggregatePersistence;
import io.vanillabp.camunda7.quarkus.sample.TestWorkflowService;

/**
 * The application of the tests of a fork's key on Quarkus. Its archive names
 * {@link Camunda7ExclusiveAcquisitionKeys} in <code>META-INF/services</code>. ShrinkWrap takes the
 * name of that file from the class, so a fork's sync renames it together with the class. A file
 * in the test resources would keep its old name in the fork.
 */
final class Camunda7AdditionalKeysApplication {

  static final String KEY = "vanillabp.adapters.c7."
      + Camunda7ExclusiveAcquisitionKeys.ACQUIRE_EXCLUSIVE;

  private Camunda7AdditionalKeysApplication() {
  }

  /**
   * The archive of the application.
   *
   * @param configuration The configuration file below <code>additional-keys/</code>, without
   *          <code>.yaml</code>. The keys are written there and not with
   *          {@code overrideConfigKey}, because Quarkus checks the keys of a file for unknown ones
   *          and those of an override not
   * @return The archive
   */
  static JavaArchive archive(
      final String configuration) {

    return archive(configuration, Camunda7ExclusiveAcquisitionKeys.class);

  }

  /**
   * The archive of an application with a second fork's key, which replaces the same old keys as
   * {@link Camunda7ExclusiveAcquisitionKeys}.
   *
   * @return The archive
   */
  static JavaArchive archiveWithTwoKeysReplacingTheSameKey() {

    return archive("application", Camunda7ExclusiveAcquisitionKeys.class, Camunda7CompetingAcquisitionKeys.class)
        .addClass(Camunda7CompetingAcquisitionKeys.class);

  }

  /**
   * The archive of the application, with the given implementations in one file in
   * <code>META-INF/services</code>. A second file of the same name would not replace the first.
   */
  private static JavaArchive archive(
      final String configuration,
      final Class<?>... implementations) {

    return ShrinkWrap
        .create(JavaArchive.class)
        .addClass(TestAggregate.class)
        .addClass(TestAggregatePersistence.class)
        .addClass(TestWorkflowService.class)
        .addClass(Camunda7ExclusiveAcquisitionKeys.class)
        .addClass(Camunda7AdditionalKeysApplication.class)
        .addAsServiceProvider(Camunda7AdditionalKeys.class, implementations)
        .addAsResource("additional-keys/%s.yaml".formatted(configuration), "application.yaml")
        .addAsResource("c7-test/processes/test-process.bpmn", "c7-test/processes/test-process.bpmn")
        .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module");

  }

  /** The messages of what a refused boot threw, one per line. */
  static String messagesOf(
      final Throwable throwable) {

    final var messages = new StringBuilder();
    for (var cause = throwable; cause != null; cause = cause.getCause() == cause
        ? null
        : cause.getCause()) {
      messages
          .append(cause.getMessage())
          .append('\n');
    }
    return messages.toString();

  }

}
