package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.function.Predicate;

import org.camunda.bpm.engine.RuntimeService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.spi.process.ProcessService;

/**
 * With DEBUG on, a reader follows every step between VanillaBP and the engine, in both
 * directions, on Spring Boot. And nothing after the start is louder than DEBUG.
 * <p>
 * The engine is embedded. So a command and the deliveries which it brings along run in one
 * thread, one inside of the other. The tests read the lines of such a thread as a whole.
 */
@SpringBootTest(classes = TestApplication.class,
    properties = "spring.datasource.url=jdbc:h2:mem:c7-trail-it;DB_CLOSE_DELAY=-1")
// the outbox and the job executor of this class must not write into the log of the next one
@DirtiesContext
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7TrailIT {

  private static final String MODULE_ID = "c7-it";

  private static final String PERSONAL_DATA = "Jane Doe";

  /**
   * One line of the trail.
   *
   * @param thread The thread which wrote it
   * @param text The line
   */
  private record Line(
                      String thread,
                      String text) {

    private String step() {

      return text.substring(0, text.indexOf(':'));

    }

    /** The step and the action it belongs to. */
    private String stepAndAction() {

      final var action = text.substring(text.indexOf("[action=") + "[action=".length());
      return "%s %s".formatted(step(), action.substring(0, action.indexOf(',')));

    }

  }

  /**
   * Keeps what VanillaBP logged. The lines come from the outbox and from the job executor.
   */
  private static class WhatWasLogged extends AppenderBase<ILoggingEvent> {

    private final List<ILoggingEvent> events = new CopyOnWriteArrayList<>();

    @Override
    protected void append(
        final ILoggingEvent event) {

      events.add(event);

    }

  }

  private final WhatWasLogged logged = new WhatWasLogged();

  private final Logger vanillaBp = (Logger) LoggerFactory.getLogger("io.vanillabp");

  private Level levelBefore;

  @Autowired
  private RuntimeService runtimeService;

  @Autowired
  private TaskTestRepository repository;

  @Autowired
  private TaskTestWorkflowService workflowService;

  @Autowired
  private SignalTestWorkflowService signalWorkflowService;

  @Autowired
  private AggregateChangedTestWorkflowService pushWorkflowService;

  @Autowired
  private ProcessService<ViewerTestAggregate> viewerProcessService;

  @Autowired
  private TransactionTemplate transactionTemplate;

  @BeforeEach
  public void readTheLog() {

    logged.setContext((LoggerContext) LoggerFactory.getILoggerFactory());
    logged.start();
    vanillaBp.addAppender(logged);
    levelBefore = vanillaBp.getLevel();
    vanillaBp.setLevel(Level.DEBUG);

  }

  @AfterEach
  public void leaveTheLogAsItWas() {

    vanillaBp.setLevel(levelBefore);
    vanillaBp.detachAppender(logged);

  }

  private List<Line> trail() {

    return logged.events
        .stream()
        .filter(event -> event.getLoggerName().equals("io.vanillabp.trail"))
        .map(event -> new Line(event.getThreadName(), event.getFormattedMessage()))
        .toList();

  }

  /**
   * Waits for a line of the trail.
   */
  private Line await(
      final Predicate<Line> line,
      final String description) {

    return AwaitPhaseTwo
        .untilAvailable(
            () -> trail().stream().filter(line).findFirst().orElse(null),
            description);

  }

  /**
   * What the thread of an operation wrote from the moment the operation went to the adapter until
   * the adapter came back.
   */
  private List<Line> whatTheAdapterDidFor(
      final String action,
      final Long aggregateId) {

    final var returned = await(
        line -> line.text().startsWith("ADAPTER_RETURNED") && line.text().contains(
            "action=%s,".formatted(action)) && line.text().contains("workflow.aggregate.id=%s,".formatted(aggregateId)),
        "the adapter to return from %s".formatted(action));
    final var ofTheThread = trail()
        .stream()
        .filter(line -> line.thread().equals(returned.thread()))
        .toList();
    final var end = ofTheThread.indexOf(returned);
    var start = end;
    while (!ofTheThread.get(start).step().equals("HANDED_TO_ADAPTER")) {
      start--;
    }
    return ofTheThread.subList(start + 1, end);

  }

  /**
   * What was written while the engine delivered one task.
   */
  private List<Line> theDeliveryOf(
      final String taskDefinition,
      final Long aggregateId) {

    final Predicate<Line> ofTheDelivery = line -> line.text().contains("action=TASK_DELIVERY,") && line.text()
        .contains("task.definition=%s,".formatted(taskDefinition)) && line.text()
            .contains("workflow.aggregate.id=%s,".formatted(aggregateId));
    await(
        ofTheDelivery.and(line -> line.step().equals("HANDED_BACK_TO_BPMS")),
        "the task '%s' to be handed back".formatted(taskDefinition));
    return trail().stream().filter(ofTheDelivery).toList();

  }

  private static List<String> steps(
      final List<Line> lines) {

    return lines.stream().map(Line::step).toList();

  }

  private static TaskTestAggregate anAggregate() {

    final var aggregate = new TaskTestAggregate();
    aggregate.setApproved(true);
    aggregate.setItems(List.of(PERSONAL_DATA));
    return aggregate;

  }

  private Long startSecondaryProcess(
      final String bpmnProcessId) {

    return transactionTemplate.execute(status -> {
      final var saved = repository.save(anAggregate());
      runtimeService
          .createProcessInstanceByKey(bpmnProcessId)
          .processDefinitionTenantId(MODULE_ID)
          .businessKey(String.valueOf(saved.getId()))
          .execute();
      return saved.getId();
    });

  }

  private String openTaskOf(
      final Long aggregateId) {

    return AwaitPhaseTwo
        .untilAvailable(
            () -> transactionTemplate
                .execute(status -> repository.findById(aggregateId).orElseThrow().getTaskId()),
            "the task to be open");

  }

  private void inATransaction(
      final Long aggregateId,
      final Function<TaskTestAggregate, ?> operation) {

    transactionTemplate
        .executeWithoutResult(status -> operation.apply(repository.findById(aggregateId).orElseThrow()));

  }

  private String workflowIdOf(
      final Long aggregateId) {

    return runtimeService
        .createProcessInstanceQuery()
        .processInstanceBusinessKey(String.valueOf(aggregateId))
        .singleResult()
        .getId();

  }

  private void nothingIsLouderThanDebugAndNoValueIsWritten() {

    assertEquals(
        List.of(),
        logged.events
            .stream()
            .filter(event -> event.getLevel().isGreaterOrEqual(Level.INFO))
            .map(ILoggingEvent::getFormattedMessage)
            .toList());
    trail().forEach(line -> assertFalse(line.text().contains(PERSONAL_DATA), line.text()));

  }

  @Test
  @DisplayName("A start is followed to the engine, and the start it reports back stands inside of the call")
  public void aStartThereAndBack() {

    final var aggregateId = transactionTemplate
        .execute(status -> workflowService.startTaskProcess(anAggregate()).getId());

    final var lines = whatTheAdapterDidFor("START_WORKFLOW", aggregateId);
    assertEquals(
        List.of(
            // is it a repeated start?
            "CALLING_BPMS START_WORKFLOW",
            "BPMS_ANSWERED START_WORKFLOW",
            // the start itself
            "CALLING_BPMS START_WORKFLOW",
            // the engine tells about the new workflow while the command still runs
            "RECEIVED_FROM_BPMS WORKFLOW_STARTED_BY_BPMS",
            "DELIVERED_BY_ADAPTER WORKFLOW_STARTED_BY_BPMS",
            "ADAPTER_ANSWERED WORKFLOW_STARTED_BY_BPMS",
            "HANDED_BACK_TO_BPMS WORKFLOW_STARTED_BY_BPMS",
            "BPMS_ANSWERED START_WORKFLOW"),
        lines.stream().map(Line::stepAndAction).toList(),
        () -> lines.toString());
    final var command = lines.get(2).text();
    assertTrue(
        command
            .startsWith(
                "CALLING_BPMS: start a workflow of the process 'TaskProcess' (tenant 'c7-it') for aggregate '%s'"
                    .formatted(aggregateId)),
        command);
    final var answer = lines.getLast().text();
    assertTrue(answer.matches("BPMS_ANSWERED: workflow '(.+)' runs .*workflow\\.id=\\1[],].*"), answer);
    assertTrue(answer.contains("adapter=c7,"), answer);

    theDeliveryOf("afterApproval", aggregateId);
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("A task is followed from the engine to the method and back")
  public void aTaskThereAndBack() {

    final var aggregateId = transactionTemplate
        .execute(status -> workflowService.startTaskProcess(anAggregate()).getId());

    final var lines = theDeliveryOf("happyTask", aggregateId);
    assertEquals("RECEIVED_FROM_BPMS", lines.getFirst().step());
    assertTrue(
        lines.getFirst().text().matches("RECEIVED_FROM_BPMS: a task at '\\w+' \\(job '.+'\\) .*"),
        lines.getFirst().text());
    final var steps = steps(lines);
    assertTrue(steps.contains("CALLING_USER_CODE"), steps.toString());
    // what the method changed goes to the engine before the task ends
    assertEquals(
        List.of("ADAPTER_ANSWERED", "CALLING_BPMS", "BPMS_ANSWERED", "HANDED_BACK_TO_BPMS"),
        steps.subList(steps.size() - 4, steps.size()));
    assertTrue(
        lines.get(lines.size() - 3).text().startsWith("CALLING_BPMS: write the shared values ["),
        lines.get(lines.size() - 3).text());
    assertTrue(
        lines.getLast().text().startsWith("HANDED_BACK_TO_BPMS: the task is complete"),
        lines.getLast().text());

    theDeliveryOf("afterApproval", aggregateId);
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("A task which stays open says so, and its completion names the workflow")
  public void aTaskWhichIsCompletedLater() {

    final var aggregateId = startSecondaryProcess("AsyncProcess");
    final var taskId = openTaskOf(aggregateId);
    final var workflowId = workflowIdOf(aggregateId);
    assertTrue(
        theDeliveryOf("asyncTask", aggregateId)
            .getLast()
            .text()
            .startsWith("HANDED_BACK_TO_BPMS: the task stays open until the application completes it"));

    inATransaction(aggregateId, aggregate -> workflowService.completeAsyncTask(aggregate, taskId));

    final var lines = whatTheAdapterDidFor("COMPLETE_TASK", aggregateId);
    assertTrue(
        lines.get(0).text().startsWith("CALLING_BPMS: look up the task '%s'".formatted(taskId)),
        lines.toString());
    assertTrue(
        lines
            .get(1)
            .text()
            .startsWith("BPMS_ANSWERED: it is open in workflow '%s'".formatted(workflowId)),
        lines.toString());
    assertTrue(
        lines
            .get(lines.size() - 2)
            .text()
            .startsWith("CALLING_BPMS: complete the task '%s'".formatted(taskId)),
        lines.toString());
    assertEquals("BPMS_ANSWERED", lines.getLast().step());
    assertTrue(lines.getLast().text().contains("workflow.id=%s".formatted(workflowId)), lines.getLast().text());
    // phase one asked the engine as well, inside the call of the application
    assertTrue(
        trail()
            .stream()
            .takeWhile(line -> !line.step().equals("PLANNED_IN_OUTBOX"))
            .anyMatch(line -> line.text().startsWith("CALLING_BPMS: look up the task '%s'".formatted(taskId))),
        () -> trail().toString());
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("A cancelation reaches the method inside of the command, and the context of the command is back afterwards")
  public void aDeliveryInsideOfACommand() {

    final var aggregateId = startSecondaryProcess("UserTaskProcess");
    final var taskId = openTaskOf(aggregateId);

    inATransaction(
        aggregateId,
        aggregate -> workflowService.cancelUserTask(aggregate, taskId, "PAYMENT_FAILED"));

    final var lines = whatTheAdapterDidFor("CANCEL_USER_TASK", aggregateId);
    final var steps = lines.stream().map(Line::stepAndAction).toList();
    final var command = lines
        .stream()
        .map(Line::text)
        .toList()
        .indexOf(
            lines
                .stream()
                .map(Line::text)
                .filter(text -> text.contains("cancel the user task '%s' with the BPMN error".formatted(taskId)))
                .findFirst()
                .orElseThrow());
    assertEquals("RECEIVED_FROM_BPMS TASK_DELIVERY", steps.get(command + 1), steps.toString());
    assertTrue(
        lines
            .get(command + 1)
            .text()
            .startsWith("RECEIVED_FROM_BPMS: the event CANCELED of the user task at 'UT_Task'"),
        lines.get(command + 1).text());
    assertEquals("HANDED_BACK_TO_BPMS TASK_DELIVERY", steps.get(steps.size() - 2), steps.toString());
    assertEquals("BPMS_ANSWERED CANCEL_USER_TASK", steps.getLast(), steps.toString());
    assertFalse(lines.getLast().text().contains("task.definition="), lines.getLast().text());

    theDeliveryOf("userTaskCancelHandled", aggregateId);
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("The cancelation of a workflow reaches the open task, and the line says so")
  public void aCanceledTask() {

    final var aggregateId = startSecondaryProcess("CancelEventProcess");
    openTaskOf(aggregateId);
    final var workflowId = workflowIdOf(aggregateId);

    transactionTemplate
        .executeWithoutResult(status -> runtimeService.deleteProcessInstance(workflowId, "not needed any more"));

    final var lines = trail()
        .stream()
        .filter(line -> line.text().contains("task.definition=awaitCancelEvent"))
        .toList();
    assertTrue(
        lines
            .stream()
            .anyMatch(line -> line.text().startsWith("RECEIVED_FROM_BPMS: the cancelation of a task at 'CE_Task'")),
        lines.toString());
    assertTrue(
        lines.getLast().text().startsWith("HANDED_BACK_TO_BPMS: the cancelation goes on"),
        lines.getLast().text());
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("A user task without a method says that nobody serves it")
  public void aUserTaskNobodyServes() {

    final var aggregateId = startSecondaryProcess("SilentUserTaskProcess");

    final var lines = trail()
        .stream()
        .filter(line -> line.text().contains("action=TASK_DELIVERY,"))
        .filter(line -> line.text().contains("workflow.aggregate.id=%s,".formatted(aggregateId)))
        .toList();
    assertEquals(List.of("RECEIVED_FROM_BPMS", "HANDED_BACK_TO_BPMS"), steps(lines));
    assertTrue(
        lines
            .getLast()
            .text()
            .startsWith("HANDED_BACK_TO_BPMS: nothing, because no method serves this user task"),
        lines.getLast().text());
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("A BPMN error is named with its code, and a failure with its class and the attempts left")
  public void anErrorAndAFailure() {

    final var failing = startSecondaryProcess("FailProcess");
    final var withAnError = startSecondaryProcess("ErrorProcess");

    // the engine cancels the element behind the error, so this is not the last line of the task
    final var error = theDeliveryOf("errorTask", withAnError);
    assertTrue(
        error.stream().anyMatch(line -> line.text().startsWith("HANDED_BACK_TO_BPMS: the BPMN error 'PAYMENT_FAILED'")),
        error.toString());

    final var failure = theDeliveryOf("alwaysFails", failing).getLast().text();
    assertTrue(
        failure.matches("HANDED_BACK_TO_BPMS: a failure with \\S+\\. Job '.+' had \\d attempt\\(s\\) left .*"),
        failure);
    // the message of the exception may hold personal data
    trail().forEach(line -> assertFalse(line.text().contains("boom-21b"), line.text()));

  }

  @Test
  @DisplayName("A correlation names the message and who got it, and a repeated one finds nobody")
  public void aCorrelation() {

    final var aggregateId = startSecondaryProcess("MessageProcess");

    inATransaction(aggregateId, aggregate -> workflowService.correlate(aggregate, "PaymentReceived"));

    final var lines = whatTheAdapterDidFor("CORRELATE_MESSAGE", aggregateId);
    assertTrue(
        lines
            .get(lines.size() - 2)
            .text()
            .startsWith(
                "CALLING_BPMS: correlate the message 'PaymentReceived' for aggregate '%s'"
                    .formatted(aggregateId)),
        lines.toString());
    assertTrue(
        lines.getLast().text().matches("BPMS_ANSWERED: execution '.+' got the message .*workflow\\.id=.*"),
        lines.getLast().text());

    theDeliveryOf("messageArrived", aggregateId);
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  /**
   * The commands and the questions of a dispatch, each with its answer.
   */
  private List<String> callsOf(
      final String action,
      final Long aggregateId) {

    return whatTheAdapterDidFor(action, aggregateId)
        .stream()
        .filter(line -> line.text().contains("action=%s,".formatted(action)))
        .map(line -> line.text().substring(0, line.text().indexOf(" [action=")))
        .toList();

  }

  private static void assertMatches(
      final List<String> patterns,
      final List<String> lines) {

    assertEquals(patterns.size(), lines.size(), lines.toString());
    for (var i = 0; i < patterns.size(); i++) {
      assertTrue(lines.get(i).matches(patterns.get(i)), "'%s' is not '%s'".formatted(lines.get(i), patterns.get(i)));
    }

  }

  @Test
  @DisplayName("A start by a message names the process definition and the message")
  public void aStartByAMessage() {

    final var aggregateId = transactionTemplate
        .execute(status -> workflowService.startByMessage(anAggregate(), "TaskRequested").getId());

    assertMatches(
        List
            .of(
                "CALLING_BPMS: ask whether a workflow of the process 'TaskProcess' .*",
                "BPMS_ANSWERED: it does not",
                "CALLING_BPMS: look up the newest version of the process 'TaskProcess' \\(tenant 'c7-it'\\)",
                "BPMS_ANSWERED: process definition 'TaskProcess:.*'",
                "CALLING_BPMS: start a workflow of process definition 'TaskProcess:.*' with the message 'TaskRequested'",
                "BPMS_ANSWERED: workflow '.+' runs"),
        callsOf("START_WORKFLOW_BY_MESSAGE", aggregateId));
    theDeliveryOf("afterApproval", aggregateId);
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("A completed user task is named, and so are the values written with it")
  public void aCompletedUserTask() {

    final var aggregateId = startSecondaryProcess("UserTaskProcess");
    final var taskId = openTaskOf(aggregateId);

    inATransaction(aggregateId, aggregate -> workflowService.completeUserTask(aggregate, taskId));

    final var calls = callsOf("COMPLETE_USER_TASK", aggregateId);
    assertTrue(calls.contains("CALLING_BPMS: complete the user task '%s'".formatted(taskId)), calls.toString());
    assertTrue(
        calls.stream().anyMatch(call -> call.startsWith("CALLING_BPMS: write the shared values [")),
        calls.toString());
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("A task canceled by the application is named with its BPMN error")
  public void aTaskCanceledByTheApplication() {

    final var aggregateId = startSecondaryProcess("AsyncCancelProcess");
    final var taskId = openTaskOf(aggregateId);

    inATransaction(
        aggregateId,
        aggregate -> workflowService.cancelAsyncTask(aggregate, taskId, "PAYMENT_FAILED"));

    final var calls = callsOf("CANCEL_TASK", aggregateId);
    assertTrue(
        calls.contains("CALLING_BPMS: cancel the task '%s' with the BPMN error 'PAYMENT_FAILED'".formatted(taskId)),
        calls.toString());
    theDeliveryOf("cancelHandled", aggregateId);
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("A signal and a changed aggregate are followed to the engine")
  public void aSignalAndAChangedAggregate() {

    transactionTemplate.executeWithoutResult(status -> signalWorkflowService.broadcast("OrderReceived"));
    await(
        line -> line.text().startsWith("CALLING_BPMS: send the signal 'OrderReceived' (tenant 'c7-it')"),
        "the signal to be sent");

    final var aggregateId = transactionTemplate.execute(status -> pushWorkflowService.startWorkflow().getId());
    whatTheAdapterDidFor("START_WORKFLOW", aggregateId);
    transactionTemplate.executeWithoutResult(status -> pushWorkflowService.becomeReady(aggregateId));

    assertMatches(
        List
            .of(
                "CALLING_BPMS: look up the workflow of aggregate '%d'".formatted(aggregateId),
                "BPMS_ANSWERED: found 1",
                "CALLING_BPMS: look up the process of workflow '.+', which says how its values are written",
                "BPMS_ANSWERED: process definition '.+'",
                "CALLING_BPMS: write the shared values \\[.+\\] at '.+'",
                "BPMS_ANSWERED: the command was accepted",
                "CALLING_BPMS: look up the called processes of workflow '.+' which work on the same aggregate",
                "BPMS_ANSWERED: none"),
        callsOf("AGGREGATE_CHANGED", aggregateId));
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

  @Test
  @DisplayName("Reading a workflow for a viewer is followed as well")
  public void theViewer() throws Exception {

    final var aggregate = transactionTemplate
        .execute(status -> viewerProcessService.startWorkflow(new ViewerTestAggregate()));
    await(
        line -> line.text().startsWith("ADAPTER_RETURNED") && line.text().contains("bpmn.process=ViewerParentProcess"),
        "the workflow to be started");

    final var definition = viewerProcessService.getProcessDefinitions(aggregate, null).getFirst();
    viewerProcessService.getBpmnXml(definition.id()).close();
    viewerProcessService.getWorkflowHistory(aggregate, null);

    final var lines = trail()
        .stream()
        .map(Line::text)
        .filter(text -> text.contains("action=READ_WORKFLOW"))
        .toList();
    for (final var expected : List
        .of(
            "CALLING_BPMS: read the process definitions of the workflow of aggregate '%s' ["
                .formatted(aggregate.getId()),
            "BPMS_ANSWERED: the process definitions [ViewerParentProcess:",
            "CALLING_BPMS: read the BPMN model of process definition 'ViewerParentProcess:",
            "BPMS_ANSWERED: the model is there",
            "CALLING_BPMS: read the history of the workflow of aggregate '%s' [".formatted(aggregate.getId()))) {
      assertTrue(lines.stream().anyMatch(line -> line.startsWith(expected)), () -> expected
          + " is missing in "
          + lines);
    }
    assertTrue(
        lines.stream().anyMatch(line -> line.matches("BPMS_ANSWERED: \\d+ elements of process definition .*")),
        lines.toString());
    nothingIsLouderThanDebugAndNoValueIsWritten();

  }

}
