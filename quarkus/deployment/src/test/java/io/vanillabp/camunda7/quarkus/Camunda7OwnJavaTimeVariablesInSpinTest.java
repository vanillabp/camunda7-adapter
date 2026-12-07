package io.vanillabp.camunda7.quarkus;

import java.time.LocalDate;
import java.util.Optional;

import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.camunda.bpm.engine.variable.Variables;
import org.camunda.bpm.engine.variable.value.ObjectValue;
import org.camunda.spin.spi.DataFormatConfigurator;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.camunda7.quarkus.javatime.JavaTimeAggregate;
import io.vanillabp.camunda7.quarkus.javatime.JavaTimeForSpin;
import io.vanillabp.camunda7.quarkus.javatime.JavaTimePersistence;
import io.vanillabp.camunda7.quarkus.javatime.JavaTimeSchedule;
import io.vanillabp.camunda7.quarkus.javatime.JavaTimeWorkflowService;
import io.vanillabp.camunda7.quarkus.javatime.OwnSchedule;
import io.vanillabp.camunda7.quarkus.javatime.SpinWithTheApplicationsClassLoader;
import io.vanillabp.camunda7.quarkus.runtime.Camunda7QuarkusEngineRegistry;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import jakarta.inject.Inject;
import jakarta.transaction.UserTransaction;

/**
 * An object variable which the application's own code writes on Quarkus, holding a
 * <code>LocalDate</code> and an <code>Optional</code>. The plain
 * <code>SpinProcessEnginePlugin</code> registers no Jackson module. So the application
 * registers them itself, with a {@link DataFormatConfigurator} named in
 * <code>META-INF/services</code>, as <code>UPGRADE.md</code> shows.
 * <p>
 * On Quarkus the plain plugin does not find that file. It reads the service files with the
 * class loader which loaded SPIN, and in tests and in dev mode that loader does not see the
 * application. So the application configures {@link SpinWithTheApplicationsClassLoader}
 * instead of the plain plugin.
 * <p>
 * Only the archive of this class holds the service file, so no other test class gets the
 * modules. ShrinkWrap writes the file from the two classes, so its name follows the
 * interface when a fork adapter renames it.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7OwnJavaTimeVariablesInSpinTest {

  private static final long TIMEOUT_MS = 20_000;

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(JavaTimeAggregate.class)
          .addClass(JavaTimeSchedule.class)
          .addClass(JavaTimePersistence.class)
          .addClass(JavaTimeWorkflowService.class)
          .addClass(OwnSchedule.class)
          .addClass(JavaTimeForSpin.class)
          .addAsServiceProvider(DataFormatConfigurator.class, JavaTimeForSpin.class)
          .addClass(SpinWithTheApplicationsClassLoader.class)
          .addAsResource("java-time/application-own-configurator.yaml", "application.yaml")
          .addAsResource(
              "c7-java-time/processes/java-time-in-spin.bpmn",
              "c7-java-time/processes/java-time-in-spin.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"))
      .overrideRuntimeConfigKey("quarkus.datasource.jdbc.url",
          "jdbc:h2:mem:c7-quarkus-own-java-time;DB_CLOSE_DELAY=-1");

  @Inject
  JavaTimeWorkflowService workflowService;

  @Inject
  Camunda7QuarkusEngineRegistry engineRegistry;

  @Inject
  UserTransaction userTransaction;

  @Test
  @DisplayName("A configurator in META-INF/services lets SPIN write and read a LocalDate and an Optional")
  public void theConfiguratorLetsSpinCarryJavaTime() throws Exception {

    final var workflow = workflowOf(start());

    final var written = new OwnSchedule(LocalDate.of(2027, 3, 4), Optional.of(LocalDate.of(2027, 4, 5)));
    runtimeService()
        .setVariable(
            workflow.getId(),
            "ownSchedule",
            Variables
                .objectValue(written)
                .serializationDataFormat("application/json")
                .create());

    Assertions.assertEquals(written, runtimeService().getVariable(workflow.getId(), "ownSchedule"));
    // the starter of version 1 registered the module with the same defaults. So this is the
    // form in which a database of version 1 holds such a date
    final var json = ((ObjectValue) runtimeService().getVariableTyped(workflow.getId(), "ownSchedule", false))
        .getValueSerialized();
    Assertions.assertTrue(json.contains("\"dueDate\":[2027,3,4]"), json);

  }

  private RuntimeService runtimeService() {

    return engineRegistry
        .engineFor("c7")
        .getRuntimeService();

  }

  private Long start() throws Exception {

    userTransaction.begin();
    try {
      final var id = workflowService
          .startWorkflow()
          .getId();
      userTransaction.commit();
      return id;
    } catch (final Exception e) {
      userTransaction.rollback();
      throw e;
    }

  }

  /**
   * Waits for the workflow. The instance is created after the commit, so asking for it right
   * away would find nothing.
   */
  private ProcessInstance workflowOf(
      final Long aggregateId) throws InterruptedException {

    final var deadline = System.currentTimeMillis() + TIMEOUT_MS;
    while (true) {
      final var workflow = runtimeService()
          .createProcessInstanceQuery()
          .processDefinitionKey("JavaTimeInSpin")
          .processInstanceBusinessKey(String.valueOf(aggregateId))
          .singleResult();
      if (workflow != null) {
        return workflow;
      }
      Assertions
          .assertTrue(
              System.currentTimeMillis() < deadline,
              "the workflow 'JavaTimeInSpin' did not reach the engine within %dms".formatted(TIMEOUT_MS));
      Thread.sleep(100);
    }

  }

}
