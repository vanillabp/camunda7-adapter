package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Supplier;

import javax.sql.DataSource;

import org.camunda.bpm.engine.RuntimeService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;

import io.vanillabp.integration.test.utils.CapturedOutput;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.test.utils.outbox.PhaseTwoOutboxReader;
import io.vanillabp.integration.test.utils.outbox.PhaseTwoOutboxReader.Entry;

/**
 * A start which the core refuses, against a real engine. The core refuses it in the start listener
 * of a called process. The engine wraps that refusal and takes the whole start back. Repeating it
 * would give the same answer, so the outbox puts the entry aside after one attempt.
 */
@SpringBootTest(classes = TestApplication.class, properties = {
    "spring.datasource.url=jdbc:h2:mem:c7-refused-call-it;DB_CLOSE_DELAY=-1"
})
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
@DirtiesContext
public class Camunda7RefusedCallIsBlockedIT {

  /**
   * Longer than two times the attempt frequency of this application, which is one second. So a
   * second attempt would have come by then.
   */
  private static final long UNTIL_A_SECOND_ATTEMPT_WOULD_HAVE_COME = 3000;

  @Autowired
  private RefusedCallCallerWorkflowService workflowService;

  @Autowired
  private RuntimeService runtimeService;

  @Autowired
  private DataSource dataSource;

  @Autowired
  private TransactionTemplate transactionTemplate;

  @Test
  @DisplayName("A start the core refuses in a called process is blocked after one attempt")
  public void aRefusedStartIsBlockedAfterOneAttempt(
      final CapturedOutput output) throws Exception {

    final var id = transactionTemplate.execute(status -> workflowService.startWorkflow().getId());

    awaitUntil(() -> entriesOf(id).stream().anyMatch(entry -> entry.attempts() > 0), "the start to be tried");
    Thread.sleep(UNTIL_A_SECOND_ATTEMPT_WOULD_HAVE_COME);

    final var entries = entriesOf(id);
    assertEquals(1, entries.size(), entries::toString);
    assertEquals(1, entries.getFirst().attempts(), entries::toString);
    assertTrue(entries.getFirst().isBlocked(), entries::toString);
    assertEquals(
        0,
        runtimeService
            .createProcessInstanceQuery()
            .processInstanceBusinessKey(String.valueOf(id))
            .count(),
        "the engine took the start back");
    // so somebody who finds the entry learns why
    assertTrue(
        output.getAllOfThisTest().contains("The start of BPMN process 'CalledOwnChildProcess' of workflow module "
            + "'c7-it' at start event 'Event_ChildStart' is refused"),
        "the log has to name the refusal of the core");

  }

  private List<Entry> entriesOf(
      final Long aggregateId) {

    return PhaseTwoOutboxReader
        .ofTheVanillaBpOutbox(dataSource)
        .entries()
        .stream()
        .filter(entry -> String.valueOf(aggregateId).equals(entry.aggregateId()))
        .toList();

  }

  private static void awaitUntil(
      final Supplier<Boolean> condition,
      final String description) throws InterruptedException {

    final var deadline = System.currentTimeMillis() + 30_000;
    while (!Boolean.TRUE.equals(condition.get())) {
      if (System.currentTimeMillis() > deadline) {
        throw new AssertionError("timed out waiting for: "
            + description);
      }
      Thread.sleep(100);
    }

  }

}
