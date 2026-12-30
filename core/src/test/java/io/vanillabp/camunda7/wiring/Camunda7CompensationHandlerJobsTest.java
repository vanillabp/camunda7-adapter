package io.vanillabp.camunda7.wiring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.delegate.BpmnError;
import org.camunda.bpm.engine.delegate.DelegateExecution;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.camunda.bpm.engine.impl.cfg.StandaloneProcessEngineConfiguration;
import org.camunda.bpm.engine.impl.context.Context;
import org.camunda.bpm.engine.impl.event.SignalEventHandler;
import org.camunda.bpm.engine.impl.jobexecutor.DefaultJobExecutor;
import org.camunda.bpm.engine.impl.jobexecutor.TimerSuspendJobDefinitionHandler;
import org.camunda.bpm.engine.impl.persistence.StrongUuidGenerator;
import org.camunda.bpm.engine.runtime.Job;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import io.vanillabp.camunda7.ParseListeners;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * Each compensation handler has a job and a transaction of its own, on a real engine. What the
 * engine does without the adapter is in {@code Camunda7CompensationTokensTest}.
 * <p>
 * A double would not help here. The question is which operation of the engine reads
 * <code>asyncBefore</code>, and how the executions of a compensation end.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7CompensationHandlerJobsTest {

  private static final String PROCESS = "BookingProcess";

  private static final Set<String> HANDLERS = Set.of("CancelRoom", "CancelFlight");

  /** An input mapping makes a scope of a handler, and the engine ends such a handler differently. */
  private static final String INPUT_MAPPING = """
      <extensionElements><camunda:inputOutput>\
      <camunda:inputParameter name="reason">storno</camunda:inputParameter>\
      </camunda:inputOutput></extensionElements>""";

  private static final String THROW_EVENT = """
      <intermediateThrowEvent id="Undo"><compensateEventDefinition /></intermediateThrowEvent>""";

  /** The schema wants the associations behind every other element of their scope. */
  private static final String ASSOCIATIONS = association("Room") + association("Flight");

  /**
   * The places a compensation can start at. In each of them two bookings are made and then
   * canceled. Some handlers have an input mapping and some have none.
   */
  enum Model {

    /** The throw event is in the process itself. */
    IN_THE_PROCESS(
        bookings("Start", "", "", "Undo") + THROW_EVENT + reportAfter("Undo") + ASSOCIATIONS),

    /** The same with handlers which are scopes. */
    WITH_INPUT_MAPPINGS(
        bookings("Start", INPUT_MAPPING, INPUT_MAPPING, "Undo") + THROW_EVENT + reportAfter("Undo") + ASSOCIATIONS),

    /** The throw event is in a subprocess. */
    IN_A_SUBPROCESS(
        start("Start")
            + flow("Start", "Trip")
            + "<subProcess id=\"Trip\">"
            + bookings("Begin", INPUT_MAPPING, "", "Undo")
            + THROW_EVENT
            + flow("Undo", "Done")
            + "<endEvent id=\"Done\" />"
            + ASSOCIATIONS
            + "</subProcess>"
            + reportAfter("Trip")),

    /** The throw event compensates a subprocess which has ended, together with what is in it. */
    OF_A_SUBPROCESS(
        start("Start")
            + flow("Start", "Trip")
            + "<subProcess id=\"Trip\">"
            + bookings("Begin", INPUT_MAPPING, "", "Booked")
            + "<endEvent id=\"Booked\" />"
            + ASSOCIATIONS
            + "</subProcess>"
            + flow("Trip", "Undo")
            + THROW_EVENT
            + reportAfter("Undo")),

    /** The end event of the process throws. */
    AT_THE_END(
        bookings("Start", "", INPUT_MAPPING, "Undo")
            + "<endEvent id=\"Undo\"><compensateEventDefinition /></endEvent>"
            + ASSOCIATIONS),

    /** A transaction of BPMN is canceled. */
    OF_A_TRANSACTION(
        start("Start")
            + flow("Start", "Trip")
            + "<transaction id=\"Trip\">"
            + bookings("Begin", "", INPUT_MAPPING, "Undo")
            + "<endEvent id=\"Undo\"><cancelEventDefinition /></endEvent>"
            + ASSOCIATIONS
            + "</transaction>"
            + "<boundaryEvent id=\"Canceled\" attachedToRef=\"Trip\"><cancelEventDefinition /></boundaryEvent>"
            + reportAfter("Canceled"));

    private final String content;

    Model(
        final String content) {

      this.content = content;

    }

  }

  // --- what a delegate of the test records ---

  /** What one delegate saw. */
  private record Run(
                     String element,
                     int transaction,
                     Object reason) {
  }

  private static final List<Run> runs = Collections.synchronizedList(new ArrayList<>());

  private static final AtomicInteger inside = new AtomicInteger();

  private static final AtomicInteger mostInsideAtOnce = new AtomicInteger();

  private static final Set<String> failing = Collections.synchronizedSet(new java.util.HashSet<>());

  private static final Set<String> throwingAnError = Collections.synchronizedSet(new java.util.HashSet<>());

  /** The delegate of every task of the models. */
  public static class Work implements JavaDelegate {

    @Override
    public void execute(
        final DelegateExecution execution) throws Exception {

      mostInsideAtOnce.accumulateAndGet(inside.incrementAndGet(), Math::max);
      try {
        final var element = execution.getCurrentActivityId();
        // the command context is the engine's unit of work and carries its transaction
        runs.add(new Run(
            element, System.identityHashCode(Context.getCommandContext()), execution.getVariable("reason")));
        // two activities which end in the same millisecond have no order for the engine
        Thread.sleep(5);
        if (failing.contains(element)) {
          throw new IllegalStateException("the airline does not answer");
        }
        if (throwingAnError.contains(element)) {
          throw new BpmnError("NotCancelable");
        }
      } finally {
        inside.decrementAndGet();
      }

    }

  }

  @BeforeEach
  public void forgetTheLastRun() {

    runs.clear();
    failing.clear();
    throwingAnError.clear();
    mostInsideAtOnce.set(0);

  }

  // --- the tests ---

  @ParameterizedTest
  @EnumSource(Model.class)
  @DisplayName("Each handler runs in a transaction of its own, the newest work is undone first, and the workflow goes on")
  public void eachHandlerHasATransactionOfItsOwn(
      final Model model) {

    final var engine = engine("own-"
        + model, true, false);
    try {
      deploy(engine, model.content);
      start(engine);
      runJobs(engine, job -> true);

      final var handlers = runsOf(HANDLERS);
      assertEquals(
          List.of("CancelFlight", "CancelRoom"),
          handlers
              .stream()
              .map(Run::element)
              .toList());
      assertEquals(2, handlers.stream().map(Run::transaction).distinct().count(), handlers::toString);
      assertEquals(
          runs.size(),
          runs.stream().map(Run::transaction).distinct().count(),
          () -> "no handler shares its transaction with any other task: "
              + runs);
      assertEquals(0, engine.getRuntimeService().createProcessInstanceQuery().count(), "the workflow has ended");
      assertEquals(0, engine.getRuntimeService().createExecutionQuery().count(), "and left nothing behind");
      if (model.content.contains("Report")) {
        assertEquals("Report", runs.getLast().element(), "what follows the compensation waits for every handler");
      }
    } finally {
      engine.close();
    }

  }

  @ParameterizedTest
  @EnumSource(Model.class)
  @DisplayName("The history shows the same elements in the same places as without the jobs")
  public void theHistoryStaysTheSame(
      final Model model) {

    assertEquals(
        historyOf("history-engine-"
            + model, model, false),
        historyOf("history-adapter-"
            + model, model, true));

  }

  /** Every element of the history with the element around it. */
  private static List<String> historyOf(
      final String database,
      final Model model,
      final boolean withTheJobs) {

    final var engine = engine(database, withTheJobs, false);
    try {
      deploy(engine, model.content);
      start(engine);
      runJobs(engine, job -> true);
      return engine
          .getHistoryService()
          .createHistoricActivityInstanceQuery()
          .list()
          .stream()
          .map(entry -> "%s in %s, %s".formatted(
              entry.getActivityId(),
              entry.getParentActivityInstanceId().equals(entry.getProcessInstanceId())
                  ? "the process"
                  : entry.getParentActivityInstanceId().replaceAll(":.*", ""),
              entry.isCanceled()
                  ? "canceled"
                  : "completed"))
          .sorted()
          .toList();
    } finally {
      engine.close();
    }

  }

  @Test
  @DisplayName("A failing handler is repeated alone, and its incident is at the handler")
  public void aFailingHandlerIsRepeatedAlone() {

    final var engine = engine("failing", true, false);
    try {
      deploy(engine, Model.WITH_INPUT_MAPPINGS.content);
      start(engine);
      failing.add("CancelFlight");

      runJobs(engine, job -> job.getRetries() > 0);

      assertEquals(3, runsOf(Set.of("CancelFlight")).size(), "the engine used every retry of this one job");
      assertEquals(1, runsOf(Set.of("CancelRoom")).size(), "the other handler had its own job and is done");
      assertTrue(runsOf(Set.of("Report")).isEmpty(), "the throw event still waits");
      final var incident = engine.getRuntimeService().createIncidentQuery().singleResult();
      assertEquals("CancelFlight", incident.getActivityId());

      failing.clear();
      final var failed = engine.getManagementService().createJobQuery().singleResult();
      engine.getManagementService().setJobRetries(failed.getId(), 1);
      runJobs(engine, job -> true);

      assertEquals(1, runsOf(Set.of("CancelRoom")).size(), "it never ran again");
      assertEquals("Report", runs.getLast().element());
      assertEquals(0, engine.getRuntimeService().createProcessInstanceQuery().count());
    } finally {
      engine.close();
    }

  }

  @Test
  @DisplayName("Handlers which wait for their job are shown below the throw event")
  public void waitingHandlersAreShownBelowTheThrowEvent() {

    final var engine = engine("tree", true, false);
    try {
      deploy(engine, Model.IN_THE_PROCESS.content);
      start(engine);
      runJobs(engine, job -> !isAtAHandler(engine, job));

      final var workflow = engine.getRuntimeService().createProcessInstanceQuery().singleResult();
      final var elements = engine.getRuntimeService().getActivityInstance(workflow.getId()).getChildActivityInstances();
      assertEquals(1, elements.length);
      assertEquals("Undo", elements[0].getActivityId());
      assertEquals(
          HANDLERS,
          Arrays
              .stream(elements[0].getChildTransitionInstances())
              .map(waiting -> waiting.getActivityId())
              .collect(Collectors.toSet()));
    } finally {
      engine.close();
    }

  }

  @ParameterizedTest
  @EnumSource(Model.class)
  @DisplayName("A workflow whose handlers wait for their jobs can be deleted")
  public void aWorkflowWithWaitingHandlersCanBeDeleted(
      final Model model) {

    final var engine = engine("deleted-"
        + model, true, false);
    try {
      deploy(engine, model.content);
      start(engine);
      runJobs(engine, job -> !isAtAHandler(engine, job));
      assertEquals(2, engine.getManagementService().createJobQuery().count());
      runs.clear();
      final var workflow = engine.getRuntimeService().createProcessInstanceQuery().singleResult();

      engine.getRuntimeService().deleteProcessInstance(workflow.getId(), "no longer needed");

      assertEquals(0, engine.getRuntimeService().createExecutionQuery().count());
      assertEquals(0, engine.getManagementService().createJobQuery().count());
      assertTrue(
          engine
              .getHistoryService()
              .createHistoricActivityInstanceQuery()
              .list()
              .stream()
              .noneMatch(entry -> HANDLERS.contains(entry.getActivityId())),
          "a handler which never started is not in the history");
    } finally {
      engine.close();
    }

  }

  @ParameterizedTest
  @EnumSource(value = Model.class, names = {
      "IN_THE_PROCESS", "IN_A_SUBPROCESS"
  })
  @DisplayName("A job of a handler also runs on an engine which knows nothing of these jobs")
  public void theJobRunsAfterAStepBack(
      final Model model) {

    final var after = engine("step-back-"
        + model, true, false);
    try {
      deploy(after, model.content);
      start(after);
      runJobs(after, job -> !isAtAHandler(after, job));
      assertEquals(2, after.getManagementService().createJobQuery().count());
    } finally {
      after.close();
    }

    final var before = engine("step-back-"
        + model, false, false);
    try {
      runJobs(before, job -> true);

      assertEquals("Report", runs.getLast().element());
      assertEquals(0, before.getRuntimeService().createProcessInstanceQuery().count());
    } finally {
      before.close();
    }

  }

  @Test
  @DisplayName("The job executor runs the handlers one after the other")
  public void theJobExecutorRunsOneHandlerAtATime() throws Exception {

    final var engine = engine("executor", true, true);
    try {
      deploy(engine, Model.WITH_INPUT_MAPPINGS.content);
      IntStream
          .range(0, 5)
          .forEach(workflow -> {
            start(engine);
            waitForTheEnd(engine);
          });

      assertEquals(10, runsOf(HANDLERS).size(), "no handler ran twice");
      assertEquals(1, mostInsideAtOnce.get(), "the jobs of one workflow exclude each other");
      assertTrue(
          runsOf(HANDLERS)
              .stream()
              .allMatch(run -> "storno".equals(run.reason())),
          "each handler got its input mapping");
    } finally {
      engine.close();
    }

  }

  @Test
  @DisplayName("A BPMN error of a handler is caught around the compensation and cancels the handler which still waits")
  public void anErrorOfAHandlerIsCaught() {

    final var engine = engine("error", true, false);
    try {
      deploy(engine, Model.IN_A_SUBPROCESS.content + """
          <boundaryEvent id="NotCancelable" attachedToRef="Trip"><errorEventDefinition /></boundaryEvent>""" + task(
          "Call") + flow("NotCancelable", "Call"));
      start(engine);
      throwingAnError.add("CancelFlight");

      runJobs(engine, job -> true);

      assertTrue(runsOf(Set.of("CancelRoom")).isEmpty(), runs::toString);
      assertEquals("Call", runs.getLast().element());
      assertEquals(0, engine.getRuntimeService().createProcessInstanceQuery().count());
      assertEquals(0, engine.getManagementService().createJobQuery().count(), "the job of the other handler is gone");
    } finally {
      engine.close();
    }

  }

  @Test
  @DisplayName("Handlers which are user tasks are open right away, without a job")
  public void userTasksAreOpenRightAway() {

    final var engine = engine("user-task", true, false);
    try {
      deploy(
          engine,
          Model.IN_THE_PROCESS.content
              .replace(handler("CancelRoom", ""), "<userTask id=\"CancelRoom\" isForCompensation=\"true\" />")
              .replace(handler("CancelFlight", ""), "<userTask id=\"CancelFlight\" isForCompensation=\"true\" />"));
      start(engine);
      runJobs(engine, job -> true);

      final var open = engine.getTaskService().createTaskQuery().list();
      assertEquals(2, open.size());
      open.forEach(task -> engine.getTaskService().complete(task.getId()));
      runJobs(engine, job -> true);
      assertEquals("Report", runs.getLast().element());
      assertEquals(0, engine.getRuntimeService().createProcessInstanceQuery().count());
    } finally {
      engine.close();
    }

  }

  /**
   * The engine compensates with the element inside of the loop and never starts the loop. That is
   * a limit of the engine and not a decision of this adapter. If this test turns red after an
   * update of the engine, the engine runs the loop now. Then the job handler of
   * {@link Camunda7CompensationHandlerJobs} has to tell a round of the loop from the handler.
   */
  @ParameterizedTest
  @CsvSource({
      "false, false", "false, true", "true, false", "true, true"
  })
  @DisplayName("A handler with a loop runs once and leaves nothing behind, with and without the jobs")
  public void aHandlerWithALoopRunsOnce(
      final boolean withTheJobs,
      final boolean sequential) {

    final var engine = engine("loop-%s-%s".formatted(withTheJobs, sequential), withTheJobs, false);
    try {
      deploy(
          engine,
          Model.IN_THE_PROCESS.content
              .replace(
                  handler("CancelRoom", ""),
                  handler("CancelRoom", """
                      <multiInstanceLoopCharacteristics isSequential="%s"><loopCardinality>3</loopCardinality>\
                      </multiInstanceLoopCharacteristics>""".formatted(sequential))));
      assertTrue(
          engine
              .getRepositoryService()
              .getBpmnModelInstance(
                  engine.getRepositoryService().createProcessDefinitionQuery().singleResult()
                      .getId()).<org.camunda.bpm.model.bpmn.instance.Activity>getModelElementById("CancelRoom")
              .getLoopCharacteristics() != null,
          "the deployed handler has the loop");
      start(engine);
      runJobs(engine, job -> true);

      assertEquals(1, runsOf(Set.of("CancelRoom")).size(), "once, and not once per item");
      assertEquals(1, runsOf(Set.of("CancelFlight")).size());
      assertEquals("Report", runs.getLast().element());
      assertEquals(0, engine.getRuntimeService().createExecutionQuery().count(), "no execution is left");
      assertEquals(0, engine.getManagementService().createJobQuery().count(), "and no job");
    } finally {
      engine.close();
    }

  }

  @Test
  @DisplayName("A process nobody claims stays as its model says, also with a flag on the handler")
  public void aProcessNobodyClaimsStaysAsModelled() {

    final var registry = new Camunda7TaskRegistry();
    final var engine = engine("unclaimed", registry, true, false);
    try {
      deploy(engine, Model.IN_THE_PROCESS.content.replace(
          "isForCompensation=\"true\"",
          "isForCompensation=\"true\" camunda:asyncBefore=\"true\""));
      start(engine);

      assertEquals(
          1,
          runs.stream().map(Run::transaction).distinct().count(),
          () -> "the whole process ran in the command which started it: "
              + runs);
      assertEquals(0, engine.getRuntimeService().createProcessInstanceQuery().count());
    } finally {
      engine.close();
    }

  }

  @Test
  @DisplayName("A workflow which was started without the jobs gets them for a compensation after the upgrade")
  public void aRunningWorkflowGetsTheJobs() {

    final var before = engine("upgrade", false, false);
    try {
      deploy(before, Model.WITH_INPUT_MAPPINGS.content);
      start(before);
      failing.add("CancelRoom");
      // the compensation was tried once, and rolled back as a whole
      assertThrows(RuntimeException.class, () -> runJobsUntilOneFails(before));
      assertEquals(2, runsOf(HANDLERS).size());
    } finally {
      before.close();
    }
    failing.clear();
    runs.clear();

    final var after = engine("upgrade", true, false);
    try {
      runJobs(after, job -> true);

      assertEquals(2, runsOf(HANDLERS).stream().map(Run::transaction).distinct().count());
      assertEquals("Report", runs.getLast().element());
      assertEquals(0, after.getRuntimeService().createProcessInstanceQuery().count());
    } finally {
      after.close();
    }

  }

  @Test
  @DisplayName("A handler which somebody starts by hand runs like any other element")
  public void aHandlerStartedByHandRuns() {

    final var engine = engine("modification", true, false);
    try {
      deploy(engine, Model.WITH_INPUT_MAPPINGS.content.replace(task("Report"), "<userTask id=\"Report\" />"));
      start(engine);
      runJobs(engine, job -> true);
      runs.clear();
      final var workflow = engine.getRuntimeService().createProcessInstanceQuery().singleResult();

      engine
          .getRuntimeService()
          .createProcessInstanceModification(workflow.getId())
          .startBeforeActivity("CancelRoom")
          .execute();
      runJobs(engine, job -> true);

      assertEquals(1, runs.size());
      assertEquals("storno", runs.getFirst().reason());
      assertEquals(
          List.of("Report"),
          engine.getRuntimeService().getActiveActivityIds(workflow.getId()),
          "the workflow still waits where it waited");
    } finally {
      engine.close();
    }

  }

  @Test
  @DisplayName("Handlers somebody else gave to the engine stay")
  public void otherHandlersStay() {

    final var configuration = new StandaloneProcessEngineConfiguration();
    final var eventHandler = new SignalEventHandler();
    final var jobHandler = new TimerSuspendJobDefinitionHandler();
    configuration.setCustomEventHandlers(List.of(eventHandler));
    configuration.setCustomJobHandlers(List.of(jobHandler));

    Camunda7CompensationHandlerJobs.applyTo(configuration, new Camunda7TaskRegistry());

    assertEquals(2, configuration.getCustomEventHandlers().size());
    assertSame(eventHandler, configuration.getCustomEventHandlers().getFirst());
    assertEquals(2, configuration.getCustomJobHandlers().size());
    assertSame(jobHandler, configuration.getCustomJobHandlers().getFirst());

  }

  // --- the engine ---

  private static ProcessEngine engine(
      final String database,
      final boolean withTheJobs,
      final boolean withTheJobExecutor) {

    final var registry = new Camunda7TaskRegistry();
    registry.registerProcess("booking", PROCESS, PROCESS);
    return engine(database, registry, withTheJobs, withTheJobExecutor);

  }

  private static ProcessEngine engine(
      final String database,
      final Camunda7TaskRegistry registry,
      final boolean withTheJobs,
      final boolean withTheJobExecutor) {

    final var dataSource = new JdbcDataSource();
    dataSource.setURL("jdbc:h2:mem:compensation-jobs-%s;DB_CLOSE_DELAY=-1".formatted(database));
    final var jobExecutor = new DefaultJobExecutor();
    jobExecutor.setWaitTimeInMillis(20);
    jobExecutor.setMaxWait(50);
    final var configuration = new StandaloneProcessEngineConfiguration();
    configuration.setDataSource(dataSource);
    configuration.setDatabaseSchemaUpdate("true");
    configuration.setProcessEngineName(database);
    configuration.setHistoryTimeToLive("P1D");
    configuration.setJobExecutor(jobExecutor);
    configuration.setJobExecutorActivate(withTheJobExecutor);
    // the ids this adapter uses
    configuration.setIdGenerator(new StrongUuidGenerator());
    ParseListeners.after(configuration,
        new Camunda7AsyncBpmnParseListener(
            new Camunda7TaskCancellationListener(null, registry), new Camunda7UserTaskEventListener(null, registry)));
    if (withTheJobs) {
      Camunda7CompensationHandlerJobs.applyTo(configuration, registry);
    }
    return configuration.buildProcessEngine();

  }

  private static void deploy(
      final ProcessEngine engine,
      final String content) {

    engine
        .getRepositoryService()
        .createDeployment()
        .addString("booking.bpmn", """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL" \
            xmlns:camunda="http://camunda.org/schema/1.0/bpmn" id="Booking" targetNamespace="http://vanillabp.io/test">
              <process id="%s" isExecutable="true">%s</process>
            </definitions>"""
            .formatted(PROCESS, content))
        .deploy();

  }

  private static void start(
      final ProcessEngine engine) {

    engine.getRuntimeService().startProcessInstanceByKey(PROCESS);

  }

  /** Runs every job the test asks for, and the ones they make, in the order they were written. */
  private static void runJobs(
      final ProcessEngine engine,
      final Predicate<Job> wanted) {

    for (var round = 0; round < 50; round++) {
      final var next = jobsOf(engine)
          .stream()
          .filter(wanted)
          .findFirst();
      if (next.isEmpty()) {
        return;
      }
      try {
        engine.getManagementService().executeJob(next.get().getId());
      } catch (final RuntimeException failed) {
        assertTrue(!failing.isEmpty(), failed::toString);
      }
    }

  }

  private static void runJobsUntilOneFails(
      final ProcessEngine engine) {

    for (var round = 0; round < 50; round++) {
      engine.getManagementService().executeJob(jobsOf(engine).getFirst().getId());
    }

  }

  private static List<Job> jobsOf(
      final ProcessEngine engine) {

    return engine
        .getManagementService()
        .createJobQuery()
        .orderByJobId()
        .asc()
        .list();

  }

  private static boolean isAtAHandler(
      final ProcessEngine engine,
      final Job job) {

    return engine
        .getManagementService()
        .createJobDefinitionQuery()
        .jobDefinitionId(job.getJobDefinitionId())
        .singleResult()
        .getActivityId()
        .startsWith("Cancel");

  }

  private static void waitForTheEnd(
      final ProcessEngine engine) {

    final var giveUpAt = System.currentTimeMillis() + 30000;
    while (engine.getRuntimeService().createProcessInstanceQuery().count() > 0) {
      assertTrue(System.currentTimeMillis() < giveUpAt, "the workflow did not end");
      java.util.concurrent.locks.LockSupport.parkNanos(20_000_000);
    }

  }

  private static List<Run> runsOf(
      final Set<String> elements) {

    return List
        .copyOf(runs)
        .stream()
        .filter(run -> elements.contains(run.element()))
        .toList();

  }

  // --- the models ---

  /** A start event and two bookings with their handlers, up to the element behind them. */
  private static String bookings(
      final String startEvent,
      final String inTheHandlerOfTheRoom,
      final String inTheHandlerOfTheFlight,
      final String next) {

    return start(startEvent) + flow(startEvent, "Room") + booking("Room", inTheHandlerOfTheRoom) + flow("Room",
        "Flight") + booking("Flight", inTheHandlerOfTheFlight) + flow("Flight", next);

  }

  private static String booking(
      final String id,
      final String inTheHandler) {

    return task(id) + """
        <boundaryEvent id="%1$sWasBooked" attachedToRef="%1$s"><compensateEventDefinition /></boundaryEvent>"""
        .formatted(id) + handler("Cancel"
            + id, inTheHandler);

  }

  private static String association(
      final String booking) {

    return """
        <association id="To%1$s" associationDirection="One" sourceRef="%1$sWasBooked" targetRef="Cancel%1$s" />"""
        .formatted(booking);

  }

  private static String handler(
      final String id,
      final String content) {

    return """
        <serviceTask id="%s" isForCompensation="true" camunda:class="%s">%s</serviceTask>"""
        .formatted(id, Work.class.getName(), content);

  }

  private static String task(
      final String id) {

    return """
        <serviceTask id="%s" camunda:class="%s" />""".formatted(id, Work.class.getName());

  }

  private static String start(
      final String id) {

    return "<startEvent id=\"%s\" />".formatted(id);

  }

  /** What follows the compensation, up to the end of the process. */
  private static String reportAfter(
      final String element) {

    return flow(element, "Report")
        + task("Report")
        + flow("Report", "End")
        + "<endEvent id=\"End\" />";

  }

  private static String flow(
      final String from,
      final String to) {

    return """
        <sequenceFlow id="%1$s_%2$s" sourceRef="%1$s" targetRef="%2$s" />""".formatted(from, to);

  }

}
