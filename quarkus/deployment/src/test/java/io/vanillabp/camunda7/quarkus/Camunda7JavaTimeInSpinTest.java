package io.vanillabp.camunda7.quarkus;

import java.util.Map;

import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.camunda.bpm.engine.variable.value.ObjectValue;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.camunda7.quarkus.javatime.JavaTimeAggregate;
import io.vanillabp.camunda7.quarkus.javatime.JavaTimePersistence;
import io.vanillabp.camunda7.quarkus.javatime.JavaTimeSchedule;
import io.vanillabp.camunda7.quarkus.javatime.JavaTimeWorkflowService;
import io.vanillabp.camunda7.quarkus.runtime.Camunda7QuarkusEngineRegistry;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import jakarta.inject.Inject;
import jakarta.transaction.UserTransaction;

/**
 * A <code>java.time</code> value inside a nested shared value, written and read by the
 * SPIN JSON dataformat on Quarkus. SPIN is added exactly as <code>UPGRADE.md</code> says:
 * the plain <code>SpinProcessEnginePlugin</code> in the section <code>engine-plugins</code>,
 * without any Jackson module.
 * <p>
 * It works because SPIN never sees a <code>java.time</code> object. VanillaBP shares such a
 * value as its ISO text, and the JSON holds that text. Then the platform reads the text back
 * into the type which the handler declares. If that ever changes, Jackson 2 refuses the
 * value without the module JSR310, and the workflow never reaches the engine.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7JavaTimeInSpinTest {

  private static final String MODULE_ID = "c7-test";

  private static final long TIMEOUT_MS = 20_000;

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(JavaTimeAggregate.class)
          .addClass(JavaTimeSchedule.class)
          .addClass(JavaTimePersistence.class)
          .addClass(JavaTimeWorkflowService.class)
          .addAsResource("java-time/application.yaml", "application.yaml")
          .addAsResource(
              "c7-java-time/processes/java-time-in-spin.bpmn",
              "c7-java-time/processes/java-time-in-spin.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"));

  @Inject
  JavaTimeWorkflowService workflowService;

  @Inject
  Camunda7QuarkusEngineRegistry engineRegistry;

  @Inject
  UserTransaction userTransaction;

  @Test
  @DisplayName("A nested LocalDate, Instant and OffsetDateTime survive SPIN JSON on the way to the handler")
  public void theNestedPointsInTimeSurviveSpin() throws Exception {

    JavaTimeWorkflowService.ARRIVED.set(null);
    final var workflow = parkedWorkflowOf(start());

    final var written = JavaTimeSchedule.SAMPLE;
    final var arrived = JavaTimeWorkflowService.ARRIVED.get();
    Assertions.assertEquals(written.getDueDate(), arrived.getDueDate());
    Assertions.assertEquals(written.getReceivedAt(), arrived.getReceivedAt());
    // equals, not isEqual: the offset has to survive as well, not only the instant
    Assertions.assertEquals(written.getPromisedAt(), arrived.getPromisedAt());

    final var schedule = (ObjectValue) runtimeService().getVariableTyped(workflow.getId(), "schedule", false);
    Assertions.assertEquals("application/json", schedule.getSerializationDataFormat());
    final var json = schedule.getValueSerialized();
    Assertions.assertTrue(json.contains("\"dueDate\":\"2027-03-04\""), json);
    Assertions.assertTrue(json.contains("\"receivedAt\":\"2026-12-07T08:09:10.123Z\""), json);
    Assertions.assertTrue(json.contains("\"promisedAt\":\"2027-03-04T17:30+05:00\""), json);
    final var members = (Map<?, ?>) runtimeService().getVariable(workflow.getId(), "schedule");
    Assertions.assertEquals("2027-03-04", members.get("dueDate"));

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
   * Waits until the workflow waits at its timer. The query sees it there only after the engine
   * committed the task. Right after the handler ran, the engine still rewrites the shared values,
   * and a test which reads them at that moment can get a variable without a value.
   */
  private ProcessInstance parkedWorkflowOf(
      final Long aggregateId) throws InterruptedException {

    final var deadline = System.currentTimeMillis() + TIMEOUT_MS;
    while (true) {
      final var workflow = runtimeService()
          .createProcessInstanceQuery()
          .processDefinitionKey("JavaTimeInSpin")
          .processInstanceBusinessKey(String.valueOf(aggregateId))
          .tenantIdIn(MODULE_ID)
          .activityIdIn("JT_Park")
          .singleResult();
      if (workflow != null) {
        return workflow;
      }
      Assertions
          .assertTrue(
              System.currentTimeMillis() < deadline,
              "the workflow did not reach its timer 'JT_Park' within %dms".formatted(TIMEOUT_MS));
      Thread.sleep(100);
    }

  }

}
