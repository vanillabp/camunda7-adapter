package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.Supplier;

import javax.sql.DataSource;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.runtime.ProcessInstance;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.test.utils.delivery.TaskDeliveryLogReader;
import io.vanillabp.integration.test.utils.delivery.TaskDeliveryLogReader.Delivery;

/**
 * A call activity which calls a process that is the process of a workflow service of its
 * own, against a real embedded Camunda 7 engine. Such a process has a workflow aggregate of
 * its own. So it is no called process in the sense of VanillaBP. A called process is one
 * which a workflow service declares as a secondary process, and only such a process
 * continues the business case of its caller.
 * <p>
 * The called process here is a workflow of its own in every respect. It gets a NEW aggregate
 * from its <code>&#64;WorkflowStartedByBpms</code> method, one row about its start, and one
 * <code>&#64;WorkflowEnded</code> call. The caller gets the same for itself. Where the caller
 * is canceled, the engine cancels the called instance with it, and both hear it. And the
 * records of the delivered tasks of the called workflow are released when IT ends, not when
 * its caller does.
 * <p>
 * The caller hands one variable to the called process, which says how long to wait.
 * <p>
 * Two ways hand more over, and the last tests measure them. A modeller may hand the business key
 * over, which on this engine IS the id of the caller's aggregate. Somebody modelled that, so it
 * counts as the name of the called workflow. None of its aggregates has that name, so its start is
 * refused, and the caller gets an incident. Or the call activity hands every variable over. The
 * adapter keeps the id of the aggregate in a process variable as well, so the caller's id travels
 * with them. That one is ignored. The adapter tells the core which workflow called, so the core
 * knows whose id it is. This holds as well where an unrelated aggregate of the called process has
 * the same id, which happens with numbers.
 */
@SpringBootTest(classes = TestApplication.class, properties = {
    // own database. Contexts are cached and live in parallel. A foreign job executor on the
    // same H2 database would compete for the jobs of this test.
    "spring.datasource.url=jdbc:h2:mem:c7-called-own-aggregate-it;DB_CLOSE_DELAY=-1",
    // the records are released at the end of a workflow only where the application asks for it
    "vanillabp.delivery.release-on-workflow-end=true",
    // the caller shares the time the called process waits, so the call activity can hand
    // it over
    "vanillabp.workflow-modules.c7-it.workflows.CalledOwnCallerProcess.declared-aggregate-values[0]=childWaitsFor"
})
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
// closed when the class is done. This IT has a database of its own, and so a context of its
// own. An engine which outlives its test keeps its job executor running against a database
// which the next classes work on.
@DirtiesContext
public class Camunda7CalledProcessWithItsOwnAggregateIT {

  @Autowired
  private CalledOwnCallerWorkflowService callerWorkflowService;

  @Autowired
  private CalledOwnCallerRepository callerRepository;

  @Autowired
  private CalledOwnChildRepository childRepository;

  @Autowired
  private CalledOwnKeyCallerWorkflowService keyCallerWorkflowService;

  @Autowired
  private CalledOwnIdCallerWorkflowService idCallerWorkflowService;

  @Autowired
  private CalledNumberCallerWorkflowService numberCallerWorkflowService;

  @Autowired
  private CalledNumberChildRepository numberChildRepository;

  @Autowired
  private ProcessEngine processEngine;

  @Autowired
  private TransactionTemplate transactionTemplate;

  @Autowired
  private DataSource applicationDataSource;

  @Test
  @DisplayName("The called process builds a new aggregate, and each workflow hears its own start and end")
  public void theCalledProcessIsAWorkflowOfItsOwn() throws Exception {

    final var callerId = transactionTemplate
        .execute(status -> callerWorkflowService.startWorkflow("PT0S").getId());
    final var callerInstance = awaitInstanceOf(String.valueOf(callerId));

    final var childInstanceId = awaitCalledInstanceOf(callerInstance);

    // the called workflow runs its task and its timer of zero seconds, so it ends. The
    // caller waits at its own timer of an hour
    final var childId = awaitBusinessKeyOf(childInstanceId);
    awaitUntil(() -> read(() -> childRepository.findById(childId).orElseThrow().getEndedAs()) != null,
        "the called workflow to end");

    assertNotEquals(String.valueOf(callerId), childId, "the called process goes by a name of its own");
    final var child = read(() -> childRepository.findById(childId).orElseThrow());
    assertTrue(childId.startsWith("called-own-"), "its own start method named it: "
        + childId);
    assertEquals("Event_ChildStart", child.getStartedAt(), "the engine reported its start");
    assertTrue(child.isWorked(), "its task ran on its own aggregate");
    assertEquals("COMPLETED/Event_ChildEnd", child.getEndedAs());
    assertEquals(1, child.getEndsHeard(), "the called workflow heard its end once");

    final var caller = read(() -> callerRepository.findById(callerId).orElseThrow());
    assertTrue(caller.isWorked(), "the caller's task ran on the caller's aggregate");
    assertEquals(null, caller.getEndedAs(), "the caller still waits at its timer");
    assertEquals(0, caller.getEndsHeard(), "and has heard of no end yet");

    final var deliveryLog = TaskDeliveryLogReader.of(applicationDataSource);
    assertEquals(1, deliveryLog.workflowStartsOfAggregate(childId).size(), () -> "one row about the start of "
        + "the called workflow: "
        + deliveryLog.workflowStarts());
    assertEquals(
        1,
        deliveryLog.workflowStartsOfAggregate(String.valueOf(callerId)).size(),
        () -> "and one about the start of the caller: "
            + deliveryLog.workflowStarts());
    assertEquals(List.of(), tasksDeliveredFor(deliveryLog, childId), "the called workflow ended, so the records "
        + "of its tasks are released");
    assertEquals(
        1,
        tasksDeliveredFor(deliveryLog, String.valueOf(callerId)).size(),
        () -> "the caller goes on, so the record of its task stays: "
            + deliveryLog.deliveries());

    // the caller's timer, now and not in an hour
    final var managementService = processEngine.getManagementService();
    final var timer = managementService
        .createJobQuery()
        .processInstanceId(callerInstance.getId())
        .singleResult();
    transactionTemplate.executeWithoutResult(status -> managementService.executeJob(timer.getId()));

    awaitUntil(() -> read(() -> callerRepository.findById(callerId).orElseThrow().getEndedAs()) != null,
        "the caller to end");
    final var endedCaller = read(() -> callerRepository.findById(callerId).orElseThrow());
    assertEquals("COMPLETED/Event_End", endedCaller.getEndedAs());
    assertEquals(1, endedCaller.getEndsHeard(), "the caller heard its end once");
    assertEquals(1, read(() -> childRepository.findById(childId).orElseThrow().getEndsHeard()),
        "and the called workflow heard nothing more");
    assertEquals(List.of(), tasksDeliveredFor(deliveryLog, String.valueOf(callerId)), "now the caller's record "
        + "is released as well");

  }

  @Test
  @DisplayName("Canceling the caller cancels the called workflow, and both hear it")
  public void cancelingTheCallerCancelsTheCalledWorkflow() throws Exception {

    final var callerId = transactionTemplate
        .execute(status -> callerWorkflowService.startWorkflow("PT1H").getId());
    final var callerInstance = awaitInstanceOf(String.valueOf(callerId));
    final var childId = awaitBusinessKeyOf(awaitCalledInstanceOf(callerInstance));
    awaitUntil(() -> read(() -> childRepository.findById(childId).orElseThrow().isWorked()),
        "the called workflow to run its task and wait");

    final var deliveryLog = TaskDeliveryLogReader.of(applicationDataSource);
    assertEquals(
        1,
        tasksDeliveredFor(deliveryLog, childId).size(),
        () -> "the called workflow waits, so the record of its task is there: "
            + deliveryLog.deliveries());

    transactionTemplate.executeWithoutResult(status -> processEngine
        .getRuntimeService()
        .deleteProcessInstance(callerInstance.getId(), "canceled by the test"));

    final var child = read(() -> childRepository.findById(childId).orElseThrow());
    assertEquals("CANCELED/null", child.getEndedAs(), "the engine took the called instance down with its caller");
    assertEquals(1, child.getEndsHeard());
    final var caller = read(() -> callerRepository.findById(callerId).orElseThrow());
    assertEquals("CANCELED/null", caller.getEndedAs());
    assertEquals(1, caller.getEndsHeard());
    assertEquals(List.of(), tasksDeliveredFor(deliveryLog, childId), "the called workflow ended, so the records "
        + "of its tasks are released");

  }

  @Test
  @DisplayName("A called process which gets the caller's business key is refused, and the caller gets an incident")
  public void handingTheBusinessKeyOverIsRefused() throws Exception {

    final var refusal = theRefusedStartOf(() -> keyCallerWorkflowService.startWorkflow().getId());

    // measured on 2026-12-19 against the embedded engine of this build
    assertTrue(refusal.contains("is refused"), refusal);
    assertTrue(refusal.contains("its business key"), () -> "the refusal names where the name came from: "
        + refusal);

  }

  @Test
  @DisplayName("A called process which gets the caller's id as a variable builds an aggregate of its own")
  public void theIdOfTheCallerIsNotTheIdOfTheCalledWorkflow() throws Exception {

    final var callerId = transactionTemplate.execute(status -> idCallerWorkflowService.startWorkflow().getId());

    final var childId = awaitBusinessKeyOf(awaitCalledInstanceOf(String.valueOf(callerId)));
    awaitUntil(() -> read(() -> childRepository.findById(childId).orElseThrow().getEndedAs()) != null,
        "the called workflow to end");

    assertTrue(childId.startsWith("called-own-"), () -> "its own start method named it: "
        + childId);
    assertTrue(read(() -> childRepository.findById(childId).orElseThrow()).isWorked(), "its task ran on its own "
        + "aggregate");

  }

  @Test
  @DisplayName("The caller's id is ignored as well where an unrelated aggregate of the called process has it")
  public void anUnrelatedAggregateWithTheIdOfTheCallerIsLeftAlone() throws Exception {

    final var sameIdOnBothSides = 42L;
    transactionTemplate.executeWithoutResult(status -> {
      final var unrelated = new CalledNumberChildAggregate();
      unrelated.setId(sameIdOnBothSides);
      numberChildRepository.save(unrelated);
    });

    transactionTemplate.executeWithoutResult(status -> numberCallerWorkflowService.startWorkflow(sameIdOnBothSides));

    final var childId = awaitBusinessKeyOf(awaitCalledInstanceOf(String.valueOf(sameIdOnBothSides)));
    assertEquals(String.valueOf(CalledNumberChildWorkflowService.FIRST_ID), childId, "its own start method named it");
    awaitUntil(
        () -> read(() -> numberChildRepository.findById(CalledNumberChildWorkflowService.FIRST_ID).orElseThrow())
            .isWorked(),
        "the task of the called workflow to run on the new aggregate");
    assertFalse(
        read(() -> numberChildRepository.findById(sameIdOnBothSides).orElseThrow()).isWorked(),
        "the unrelated aggregate has nothing to do with this workflow");

  }

  /**
   * Starts a caller whose call activity is refused, and waits for the incident.
   *
   * @return The message of the incident
   */
  private String theRefusedStartOf(
      final Supplier<Long> startTheCaller) throws InterruptedException {

    final var childrenBefore = childRepository.count();
    final var callerId = transactionTemplate.execute(status -> startTheCaller.get());
    final var callerInstance = awaitInstanceOf(String.valueOf(callerId));

    final var runtimeService = processEngine.getRuntimeService();
    awaitUntil(
        () -> runtimeService.createIncidentQuery().processInstanceId(callerInstance.getId()).count() > 0,
        "the call activity to fail");

    final var incident = runtimeService
        .createIncidentQuery()
        .processInstanceId(callerInstance.getId())
        .singleResult();
    assertEquals("Event_Job", incident.getActivityId(), "the job in front of the call activity failed");
    assertEquals(childrenBefore, childRepository.count(), "no aggregate was built for the called process");
    assertEquals(
        0,
        processEngine
            .getHistoryService()
            .createHistoricProcessInstanceQuery()
            .superProcessInstanceId(callerInstance.getId())
            .count(),
        "and the called instance was rolled back with the job");
    return incident.getIncidentMessage();

  }

  private static List<Delivery> tasksDeliveredFor(
      final TaskDeliveryLogReader deliveryLog,
      final String aggregateId) {

    return deliveryLog
        .deliveries()
        .stream()
        .filter(delivery -> aggregateId.equals(delivery.aggregateId()))
        .toList();

  }

  private ProcessInstance awaitInstanceOf(
      final String businessKey) throws InterruptedException {

    final var runtimeService = processEngine.getRuntimeService();
    // the engine starts the instance after the commit of the caller's transaction
    awaitUntil(
        () -> runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(businessKey).count() == 1,
        "the instance of '"
            + businessKey
            + "' to start");
    return runtimeService.createProcessInstanceQuery().processInstanceBusinessKey(businessKey).singleResult();

  }

  /** The id of the instance which the call activity of the given caller started. */
  private String awaitCalledInstanceOf(
      final ProcessInstance caller) throws InterruptedException {

    return awaitCalledInstanceOf(caller.getBusinessKey());

  }

  /**
   * The same for a caller which may have ended already.
   */
  private String awaitCalledInstanceOf(
      final String businessKeyOfTheCaller) throws InterruptedException {

    try {
      awaitUntil(
          () -> calledBy(businessKeyOfTheCaller) != null,
          "the call activity of the caller to start the called process");
    } catch (AssertionError e) {
      // the incidents say why, where there are any
      throw new AssertionError(e.getMessage()
          + ", incidents of this engine: "
          + processEngine
              .getRuntimeService()
              .createIncidentQuery()
              .list()
              .stream()
              .map(incident -> incident.getActivityId()
                  + ": "
                  + incident.getIncidentMessage())
              .toList());
    }
    return calledBy(businessKeyOfTheCaller);

  }

  /** The instance called by the workflow of that name, or null while there is none. */
  private String calledBy(
      final String businessKeyOfTheCaller) {

    final var historyService = processEngine.getHistoryService();
    return historyService
        .createHistoricProcessInstanceQuery()
        .list()
        .stream()
        .filter(called -> called.getSuperProcessInstanceId() != null)
        .filter(called -> businessKeyOfTheCaller
            .equals(historyService
                .createHistoricProcessInstanceQuery()
                .processInstanceId(called.getSuperProcessInstanceId())
                .singleResult()
                .getBusinessKey()))
        .map(org.camunda.bpm.engine.history.HistoricProcessInstance::getId)
        .findFirst()
        .orElse(null);

  }

  private String awaitBusinessKeyOf(
      final String processInstanceId) throws InterruptedException {

    final var historyService = processEngine.getHistoryService();
    final Supplier<String> businessKey = () -> historyService
        .createHistoricProcessInstanceQuery()
        .processInstanceId(processInstanceId)
        .singleResult()
        .getBusinessKey();
    awaitUntil(() -> businessKey.get() != null, "the called instance to get a name");
    return businessKey.get();

  }

  private <T> T read(
      final Supplier<T> read) {

    return transactionTemplate.execute(status -> read.get());

  }

  private void awaitUntil(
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
