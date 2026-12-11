package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.camunda.bpm.engine.variable.value.ObjectValue;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A <code>java.time</code> value inside a nested shared value, written and read by the
 * SPIN JSON dataformat. SPIN is added exactly as <code>UPGRADE.md</code> tells a version-1
 * application to add it: the plain <code>SpinProcessEnginePlugin</code> in the section
 * <code>engine-plugins</code>, without the Jackson modules which the Spring Boot starter of
 * version 1 registered.
 * <p>
 * It works because SPIN never sees a <code>java.time</code> object. VanillaBP shares such a
 * value as its ISO text, and the JSON holds that text. Then the platform reads the text back
 * into the type which the handler declares. If that ever changes, Jackson 2 refuses the
 * value without the module JSR310, and this test fails at the start of the workflow.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@SpringBootTest(classes = TestApplication.class, properties = {
    "spring.datasource.url=jdbc:h2:mem:c7-java-time-in-spin-it;DB_CLOSE_DELAY=-1", "vanillabp.workflow-modules.c7-it.adapters.c7.resources-location=classpath*:c7-it/java-time", "vanillabp.adapters.c7.serialization-format=application/json", "vanillabp.adapters.c7.engine-plugins.spin.plugin-class=org.camunda.spin.plugin.impl.SpinProcessEnginePlugin"
})
@DirtiesContext
public class Camunda7JavaTimeInSpinJsonIT {

  private static final String MODULE_ID = "c7-it";

  @Autowired
  private RuntimeService runtimeService;

  @Autowired
  private TransactionTemplate transactionTemplate;

  @Autowired
  private JavaTimeWorkflowService javaTimeService;

  private ProcessInstance workflow;

  @BeforeEach
  void startTheWorkflowOnce() {

    if (workflow != null) {
      return;
    }
    JavaTimeWorkflowService.ARRIVED.set(null);
    final var aggregateId = transactionTemplate.execute(status -> {
      final var aggregate = new JavaTimeAggregate();
      aggregate.fillWithTheSample();
      return javaTimeService
          .start(aggregate)
          .getId();
    });
    // Right after the handler ran, the engine still rewrites the shared values, and a test which
    // reads them at that moment can get a variable without a value. At the timer the engine
    // committed the task.
    workflow = AwaitPhaseTwo
        .untilAvailable(
            () -> runtimeService
                .createProcessInstanceQuery()
                .processDefinitionKey("JavaTimeInSpin")
                .processInstanceBusinessKey(String.valueOf(aggregateId))
                .tenantIdIn(MODULE_ID)
                .activityIdIn("JT_Park")
                .singleResult(),
            "the workflow 'JavaTimeInSpin' of aggregate %s has to reach its timer 'JT_Park'".formatted(aggregateId));

  }

  @Test
  @DisplayName("A nested LocalDate, Instant and OffsetDateTime reach the handler as the values written")
  void theNestedPointsInTimeReachTheHandler() {

    final var arrived = JavaTimeWorkflowService.ARRIVED.get();
    final var written = JavaTimeSchedule.SAMPLE;
    assertEquals(written.getDueDate(), arrived.getDueDate());
    assertEquals(written.getReceivedAt(), arrived.getReceivedAt());
    // equals, not isEqual: the offset has to survive as well, not only the instant
    assertEquals(written.getPromisedAt(), arrived.getPromisedAt());

  }

  @Test
  @DisplayName("SPIN holds the nested points in time as their ISO text")
  void spinHoldsTheIsoText() {

    final var schedule = (ObjectValue) runtimeService
        .getVariableTyped(workflow.getId(), "schedule", false);
    assertEquals("application/json", schedule.getSerializationDataFormat());
    final var json = schedule.getValueSerialized();
    assertTrue(json.contains("\"dueDate\":\"2027-03-04\""), json);
    assertTrue(json.contains("\"receivedAt\":\"2026-12-07T08:09:10.123Z\""), json);
    assertTrue(json.contains("\"promisedAt\":\"2027-03-04T17:30+05:00\""), json);

    final var members = (Map<?, ?>) runtimeService.getVariable(workflow.getId(), "schedule");
    assertEquals("2027-03-04", members.get("dueDate"));

  }

}
