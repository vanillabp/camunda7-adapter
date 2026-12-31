package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;

import io.vanillabp.camunda7.springboot.engine.Camunda7EngineHolder;
import io.vanillabp.integration.extension.spi.resolver.TaskDeliveryLogResolver;
import io.vanillabp.integration.spi.TaskDelivery;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * Whether the end of a workflow gets into the row VanillaBP keeps about its start, asserted against
 * the real engine. A row with an end is deleted one day without a question to the engine, so only an
 * end which stays may get there.
 * <p>
 * An engine on the datasource of the application ends the workflow in the transaction the row is
 * written in. An engine on a datasource of its own commits afterwards, and may still roll the end
 * back. The application hears of the end on both.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7EndInTheStartRowIT {

  /** What both engines are asked. */
  abstract static class AWorkflowWhichEnds {

    @Autowired
    private EndKindTerminateWorkflowService workflowService;

    @Autowired
    private EndKindTerminateRepository repository;

    @Autowired
    private TaskDeliveryLogResolver deliveryLogs;

    @Autowired
    private TransactionTemplate transactionTemplate;

    /**
     * Runs a workflow to its end and reads the row about its start. The end is written after the
     * method of the application, so the row may follow a moment later.
     */
    TaskDelivery rowOfAnEndedWorkflow(
        final String adapterId,
        final boolean withItsEnd) {

      final var aggregateId = transactionTemplate.execute(status -> workflowService.startWorkflow().getId());
      AwaitPhaseTwo.until(
          () -> repository.findById(aggregateId).orElseThrow().getEndedAs() != null,
          "the application to hear of the end");
      AwaitPhaseTwo.until(
          () -> (rowOf(aggregateId) != null) && (!withItsEnd || (rowOf(aggregateId).taskClosedAt() != null)),
          "the row about the start of the workflow");
      final var row = rowOf(aggregateId);
      assertEquals(adapterId, row.adapterId(), "the workflow ran on the other engine, so this proves nothing");
      return row;

    }

    TaskDelivery rowOf(
        final Object aggregateId) {

      return deliveryLogs
          .resolveFor(EndKindTerminateAggregate.class)
          .workflowStartOf("c7-it", "EndKindTerminateProcess", String.valueOf(aggregateId))
          .orElse(null);

    }

  }

  @Nested
  @SpringBootTest(classes = TestApplication.class, properties = {
      // a database of its own. Test contexts are cached and live in parallel, and an engine
      // of another context would poll the jobs of this one.
      "spring.datasource.url=jdbc:h2:mem:c7-end-in-row-it;DB_CLOSE_DELAY=-1"
  })
  @DirtiesContext
  class OnTheDataSourceOfTheApplication extends AWorkflowWhichEnds {

    @Test
    @DisplayName("On the datasource of the application the row holds the end of the workflow")
    public void theRowHoldsTheEnd() {

      assertNotNull(rowOfAnEndedWorkflow("c7", true).taskClosedAt());

    }

  }

  @Nested
  @SpringBootTest(classes = {
      TestApplication.class, Camunda7AggregateSyncOnAnOwnDataSourceIT.NamedDataSourceConfiguration.class
  }, properties = {
      "spring.datasource.url=jdbc:h2:mem:c7-end-in-row-own-datasource-it;DB_CLOSE_DELAY=-1",
      // new workflows start in c7b, the engine on its own datasource
      "vanillabp.prioritized-adapters=c7b,c7", "vanillabp.adapters.c7b.type=camunda7", "vanillabp.adapters.c7b.name-clash-avoidance=by-adapter", "vanillabp.adapters.c7b.data-source-name=c7bDataSource", "vanillabp.workflow-modules.c7-it.adapters.c7b.resources-location=classpath*:c7-it/processes"
  })
  @DirtiesContext
  class OnADataSourceOfItsOwn extends AWorkflowWhichEnds {

    @Autowired
    @Qualifier("Camunda7_Engine_c7b")
    private Camunda7EngineHolder engine;

    @Test
    @DisplayName("On a datasource of its own the application hears of the end, and the row does not hold it")
    public void theRowHoldsNoEnd() {

      final var aggregateId = rowOfAnEndedWorkflow("c7b", false).workflowAggregateId();
      // the engine commits after everything VanillaBP does about the end, so nothing is written later
      AwaitPhaseTwo.until(
          () -> engine
              .getHistoryService()
              .createHistoricProcessInstanceQuery()
              .processInstanceBusinessKey(aggregateId)
              .finished()
              .count() == 1,
          "the engine to commit the end");
      assertNull(rowOf(aggregateId).taskClosedAt(), "the engine may still roll this end back");

    }

  }

}
