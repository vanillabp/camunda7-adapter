package io.vanillabp.camunda7.wiring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.delegate.JavaDelegate;
import org.camunda.bpm.engine.impl.RepositoryServiceImpl;
import org.camunda.bpm.engine.impl.bpmn.parser.BpmnParseListener;
import org.camunda.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.camunda.bpm.engine.impl.persistence.entity.JobEntity;
import org.camunda.bpm.engine.impl.persistence.entity.ProcessDefinitionEntity;
import org.camunda.bpm.engine.impl.pvm.process.ScopeImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.test.utils.CapturedOutput;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * Where the transactions of a claimed process begin and end, on a real engine.
 * <p>
 * The first two tests read the flags of one element of every type. The others run a workflow,
 * because only the engine shows what a flag does to a transaction.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7TransactionBoundariesTest {

  private static final String EVERY_ELEMENT = "/transaction-boundaries/every-element.bpmn";

  private static final String WHAT_THE_MODEL_SAYS = "as modelled";

  /**
   * What each element ends up with: "before", "after", both, "none", or what the model says.
   */
  private static final String EXPECTED = """
      Start_Plain                          none
      Start_Message                        none
      Start_Signal                         none
      Start_Conditional                    none
      Start_Timer                          none
      Task_Service                         before after
      Task_Send                            before after
      Task_Rule                            before after
      Task_Decision                        before after
      Task_Script                          before after
      Task_User                            after
      Task_Receive                         after
      Task_Plain                           none
      Task_Manual                          none
      Sub                                  none
      Start_InSub                          none
      Call                                 none
      Transaction                          none
      Start_InTransaction                  none
      End_Cancel                           as modelled
      Boundary_Cancel                      none
      Multi_Service                        before after
      Multi_Service#multiInstanceBody      as modelled
      Multi_Call                           none
      Multi_Call#multiInstanceBody         as modelled
      Gateway_Exclusive                    none
      Gateway_Inclusive                    none
      Gateway_Parallel                     none
      Gateway_EventBased                   none
      Catch_Message                        none
      Catch_MessageAfterGateway            none
      Catch_Signal                         none
      Catch_Timer                          none
      Catch_Conditional                    none
      Catch_Link                           none
      Throw_Plain                          as modelled
      Throw_Message                        as modelled
      Throw_Signal                         as modelled
      Throw_Escalation                     as modelled
      Throw_Compensation                   as modelled
      Throw_MessageWithAnImplementation    before after
      Throw_MessageWithATopic              before after
      End_Plain                            as modelled
      End_Message                          as modelled
      End_Signal                           as modelled
      End_Escalation                       as modelled
      End_Compensation                     as modelled
      End_Error                            as modelled
      End_Terminate                        as modelled
      End_MessageWithAnImplementation      before after
      With_Message                         after
      With_Signal                          after
      With_Timer                           after
      With_Conditional                     after
      With_Escalation                      after
      With_Compensation                    before after
      Boundary_Message                     none
      Boundary_Signal                      none
      Boundary_Timer                       none
      Boundary_Conditional                 none
      Boundary_Escalation                  none
      Boundary_Compensation                none
      Handler_Compensation                 before after
      ErrorAt_Service                      before after
      ErrorAt_User                         after
      ErrorAt_Call                         after
      ErrorAt_Sub                          after
      Start_InErrorAtSub                   none
      ErrorAt_MultiService                 before after
      ErrorAt_MultiService#multiInstanceBody after
      Boundary_ErrorAtService              none
      Boundary_ErrorAtUser                 none
      Boundary_ErrorAtCall                 none
      Boundary_ErrorAtSub                  none
      Boundary_ErrorAtMultiService         none
      EventSub_Message                     none
      EventSub_Signal                      none
      EventSub_Timer                       none
      EventSub_Conditional                 none
      EventSub_Escalation                  none
      EventSub_Error                       none
      EventSubStart_Message                before
      EventSubStart_Signal                 none
      EventSubStart_Timer                  none
      EventSubStart_Conditional            none
      EventSubStart_Escalation             none
      EventSubStart_Error                  none
      """;

  /**
   * A message is thrown, and the element behind it fails the first time. That element is a
   * gateway which evaluates a condition, so no task and no wait state separates the two.
   */
  private static final String MESSAGE_THEN_FAILURE = """
          <bpmn:startEvent id="Start" />
          <bpmn:sequenceFlow id="Flow_1" sourceRef="Start" targetRef="Send" />
          <bpmn:intermediateThrowEvent id="Send">
            <bpmn:messageEventDefinition id="Definition_1" messageRef="Message_1" camunda:delegateExpression="${send}" />
          </bpmn:intermediateThrowEvent>
          <bpmn:sequenceFlow id="Flow_2" sourceRef="Send" targetRef="Decide" />
          <bpmn:exclusiveGateway id="Decide" default="Flow_4" />
          <bpmn:sequenceFlow id="Flow_4" sourceRef="Decide" targetRef="Other_End" />
          <bpmn:endEvent id="Other_End" />
          <bpmn:sequenceFlow id="Flow_3" sourceRef="Decide" targetRef="End">
            <bpmn:conditionExpression xsi:type="bpmn:tFormalExpression">${decision.failsOnce()}</bpmn:conditionExpression>
          </bpmn:sequenceFlow>
          <bpmn:endEvent id="End" />
      """;

  private final List<ProcessEngine> engines = new ArrayList<>();

  private final AtomicInteger messagesSent = new AtomicInteger();

  @AfterEach
  public void closeTheEngines() {

    engines.forEach(ProcessEngine::close);

  }

  @Test
  @DisplayName("Every element has its flags, whatever the model asks for")
  public void aModelFullOfFlags() throws Exception {

    assertFlags(everyElement(), "before after");

  }

  @Test
  @DisplayName("Every element has its flags where the model has none")
  public void aModelWithoutFlags() throws Exception {

    assertFlags(withoutFlags(everyElement()), "none");

  }

  private void assertFlags(
      final String model,
      final String whatTheModelAsksFor) {

    final var expected = new TreeMap<String, String>();
    EXPECTED.lines().forEach(line -> {
      final var parts = line.split("\\s+", 2);
      expected
          .put(
              parts[0],
              WHAT_THE_MODEL_SAYS.equals(parts[1])
                  ? whatTheModelAsksFor
                  : parts[1]);
    });

    final var engine = engine("every-element", true);
    deploy(engine, model);
    final var actual = new TreeMap<String, String>();
    engine
        .getRepositoryService()
        .createProcessDefinitionQuery()
        .list()
        .forEach(definition -> collectFlags(
            (ProcessDefinitionEntity) ((RepositoryServiceImpl) engine.getRepositoryService())
                .getDeployedProcessDefinition(definition.getId()),
            actual));

    assertEquals(lines(expected), lines(actual));

  }

  private static String lines(
      final Map<String, String> flags) {

    final var lines = new StringBuilder();
    flags.forEach((
        element,
        value) -> lines.append(element).append(": ").append(value).append('\n'));
    return lines.toString();

  }

  private static void collectFlags(
      final ScopeImpl scope,
      final Map<String, String> flags) {

    scope.getActivities().forEach(activity -> {
      final var names = new ArrayList<String>();
      if (activity.isAsyncBefore()) {
        names.add("before");
      }
      if (activity.isAsyncAfter()) {
        names.add("after");
      }
      flags
          .put(
              activity.getId(),
              names.isEmpty()
                  ? "none"
                  : String.join(" ", names));
      collectFlags(activity, flags);
    });

  }

  @Test
  @DisplayName("A message is sent once, although what follows it fails and is repeated")
  public void aFailureBehindAMessageDoesNotSendItAgain() {

    final var engine = engine("message-once", true);
    deploy(engine, process(MESSAGE_THEN_FAILURE));
    engine.getRuntimeService().startProcessInstanceByKey("Process");

    runEveryJobUntilTheWorkflowEnds(engine);

    assertEquals(1, messagesSent.get(), "the message has a transaction of its own");

  }

  @Test
  @DisplayName("Without the adapter the engine sends the same message twice")
  public void theEngineAloneSendsItAgain() {

    // the counterpart: it shows that the failure really reaches back to the message where no
    // flag stops it. A flag of the model gives the start a job which can be repeated
    final var engine = engine("message-twice", false);
    deploy(
        engine,
        process(MESSAGE_THEN_FAILURE.replace("id=\"Send\"", "id=\"Send\" camunda:asyncBefore=\"true\"")));
    engine.getRuntimeService().startProcessInstanceByKey("Process");

    runEveryJobUntilTheWorkflowEnds(engine);

    assertEquals(2, messagesSent.get());

  }

  @Test
  @DisplayName("A message end event which fails is repeated on its own, and the workflow ends afterwards")
  public void aMessageEndEventRunsInAJob() {

    final var engine = engine("message-end", true);
    deploy(engine, process(
        """
                <bpmn:startEvent id="Start" />
                <bpmn:sequenceFlow id="Flow_1" sourceRef="Start" targetRef="End" />
                <bpmn:endEvent id="End">
                  <bpmn:messageEventDefinition id="Definition_1" messageRef="Message_1" camunda:delegateExpression="${send}" />
                </bpmn:endEvent>
            """));

    engine.getRuntimeService().startProcessInstanceByKey("Process");
    assertEquals(0, messagesSent.get(), "the start only writes the job");

    runEveryJobUntilTheWorkflowEnds(engine);

    assertEquals(1, messagesSent.get());

  }

  @Test
  @DisplayName("A start by message still answers the caller when the start listener refuses it")
  public void aRefusedStartReachesTheCaller() {

    final var engine = engine("refused-start", true);
    deploy(engine, process("""
            <bpmn:startEvent id="Start" camunda:asyncBefore="true">
              <bpmn:messageEventDefinition id="Definition_1" messageRef="Message_1" />
            </bpmn:startEvent>
            <bpmn:sequenceFlow id="Flow_1" sourceRef="Start" targetRef="End" />
            <bpmn:endEvent id="End" />
        """));

    final var start = engine
        .getRuntimeService()
        .createMessageCorrelation("a-message")
        .processInstanceBusinessKey("nobody-knows-this-workflow");
    assertThrows(RuntimeException.class, start::correlateStartMessage);

    assertEquals(
        0,
        engine.getRuntimeService().createProcessInstanceQuery().count(),
        "a refused start leaves no workflow behind");

  }

  @Test
  @DisplayName("Workflows waiting at a flag of the model go on under a listener which takes the flag away")
  public void workflowsWhichAlreadyWaitGoOn() {

    // what version 2.0 left in the database: the flags of the model count
    final var before = engine("already-waiting", false);
    deploy(before, process(
        """
                <bpmn:startEvent id="Start" />
                <bpmn:sequenceFlow id="Flow_1" sourceRef="Start" targetRef="Decide" />
                <bpmn:exclusiveGateway id="Decide" camunda:asyncBefore="true" camunda:asyncAfter="true" />
                <bpmn:sequenceFlow id="Flow_2" sourceRef="Decide" targetRef="Wait" />
                <bpmn:intermediateCatchEvent id="Wait" camunda:asyncBefore="true" camunda:asyncAfter="true">
                  <bpmn:messageEventDefinition id="Definition_1" messageRef="Message_1" />
                </bpmn:intermediateCatchEvent>
                <bpmn:sequenceFlow id="Flow_3" sourceRef="Wait" targetRef="Send" />
                <bpmn:intermediateThrowEvent id="Send">
                  <bpmn:messageEventDefinition id="Definition_2" messageRef="Message_1" camunda:delegateExpression="${send}" />
                </bpmn:intermediateThrowEvent>
                <bpmn:sequenceFlow id="Flow_4" sourceRef="Send" targetRef="End" />
                <bpmn:endEvent id="End" />
            """));
    final var runtime = before.getRuntimeService();
    // one workflow per place where a job or a subscription can wait
    for (final var jobsToRun : List.of(0, 1, 2, 3)) {
      final var businessKey = "after-%d-jobs".formatted(jobsToRun);
      final var instance = runtime.startProcessInstanceByKey("Process", businessKey).getId();
      for (int job = 0; job < jobsToRun; ++job) {
        runTheOnlyJobOf(before, instance);
      }
    }
    final var behindTheMessage = runtime.startProcessInstanceByKey("Process", "behind-the-message").getId();
    for (int job = 0; job < 3; ++job) {
      runTheOnlyJobOf(before, behindTheMessage);
    }
    runtime.correlateMessage("a-message", "behind-the-message");
    assertEquals(
        4,
        before.getManagementService().createJobQuery().count(),
        "four workflows wait at a job, and the fifth waits for its message");

    final var after = engine("already-waiting", true);
    after.getManagementService().registerDeploymentForJobExecutor(
        after.getRepositoryService().createDeploymentQuery().singleResult().getId());
    runEveryJob(after);
    after
        .getRuntimeService()
        .createProcessInstanceQuery()
        .list()
        .forEach(instance -> after.getRuntimeService().correlateMessage("a-message", instance.getBusinessKey()));
    // the version was deployed before the flags of the message existed, and gets their jobs
    // all the same
    assertEquals(4, after.getManagementService().createJobQuery().activityId("Send").count());
    runEveryJobUntilTheWorkflowEnds(after);

    assertEquals(5, messagesSent.get(), "every workflow sent its message once");

  }

  @Test
  @DisplayName("A job the model asks for and wants to run next to others stays that way")
  public void aModelledJobWhichIsNotExclusiveStays() {

    final var engine = engine("not-exclusive", true);
    deploy(engine, process(
        """
                <bpmn:startEvent id="Start" />
                <bpmn:sequenceFlow id="Flow_1" sourceRef="Start" targetRef="Work" />
                <bpmn:serviceTask id="Work" camunda:delegateExpression="${send}" camunda:asyncBefore="true" camunda:exclusive="false" />
                <bpmn:sequenceFlow id="Flow_2" sourceRef="Work" targetRef="End" />
                <bpmn:endEvent id="End" />
            """));
    engine.getRuntimeService().startProcessInstanceByKey("Process");

    final var job = (JobEntity) engine.getManagementService().createJobQuery().singleResult();
    assertFalse(job.isExclusive());

  }

  @Test
  @DisplayName("One INFO line per process names the flags which do not count, and only those")
  public void theFlagsWhichDoNotCountAreNamed(
      final CapturedOutput output) {

    final var engine = engine("flags-named", true);
    final var alreadyLogged = output.getAll().length();
    deploy(engine, process("""
            <bpmn:startEvent id="Start" />
            <bpmn:sequenceFlow id="Flow_1" sourceRef="Start" targetRef="Decide" />
            <bpmn:exclusiveGateway id="Decide" camunda:asyncBefore="true" />
            <bpmn:sequenceFlow id="Flow_2" sourceRef="Decide" targetRef="Work" />
            <bpmn:serviceTask id="Work" camunda:delegateExpression="${send}" camunda:asyncBefore="true" />
            <bpmn:sequenceFlow id="Flow_3" sourceRef="Work" targetRef="Approve" />
            <bpmn:userTask id="Approve" camunda:asyncBefore="true" camunda:asyncAfter="true" />
            <bpmn:sequenceFlow id="Flow_4" sourceRef="Approve" targetRef="End" />
            <bpmn:endEvent id="End" camunda:asyncBefore="true" />
        """));

    final var lines = output
        .getAll()
        .substring(alreadyLogged)
        .lines()
        .filter(line -> line.contains("do not count"))
        .toList();
    assertEquals(1, lines.size(), lines::toString);
    final var line = lines.getFirst();
    assertTrue(line.contains("INFO"), line);
    assertTrue(line.contains("'Process'"), line);
    assertTrue(line.contains(": asyncBefore of 'Decide', asyncBefore of 'Approve'."), line);

  }

  @Test
  @DisplayName("A model without such a flag is not mentioned")
  public void aModelWithoutSuchAFlagIsNotMentioned(
      final CapturedOutput output) {

    final var engine = engine("nothing-named", true);
    final var alreadyLogged = output.getAll().length();
    deploy(engine, process(MESSAGE_THEN_FAILURE));

    assertFalse(output.getAll().substring(alreadyLogged).contains("do not count"));

  }

  // --- the engine ---

  private ProcessEngine engine(
      final String database,
      final boolean withTheListenerOfTheAdapter) {

    final var configuration = new StandaloneInMemProcessEngineConfiguration();
    configuration.setJdbcUrl("jdbc:h2:mem:boundaries-%s;DB_CLOSE_DELAY=-1".formatted(database));
    configuration.setDatabaseSchemaUpdate("true");
    configuration.setProcessEngineName(database
        + "-"
        + engines.size());
    configuration.setJobExecutorActivate(false);
    configuration.setHistoryTimeToLive("P30D");
    configuration.setBeans(new java.util.HashMap<>(Map.of(
        "send", (JavaDelegate) execution -> messagesSent.incrementAndGet(),
        "decision", new ADecisionWhichFailsOnce())));
    if (withTheListenerOfTheAdapter) {
      final var registry = new Camunda7TaskRegistry();
      List
          .of("Process", "EveryElement", "StartedByATimer")
          .forEach(process -> registry.registerProcess("module", process, process));
      // a list the engine appends its own listeners to, so an immutable one breaks it
      configuration
          .setCustomPreBPMNParseListeners(
              new ArrayList<BpmnParseListener>(
                  List
                      .of(
                          new Camunda7AsyncBpmnParseListener(
                              new Camunda7TaskCancellationListener(null, registry), new Camunda7UserTaskEventListener(
                                  null, registry), kind -> execution -> {
                                    if ("nobody-knows-this-workflow".equals(execution.getProcessBusinessKey())) {
                                      throw new IllegalStateException("refused");
                                    }
                                  }))));
    }
    final var engine = configuration.buildProcessEngine();
    engines.add(engine);
    return engine;

  }

  private static void deploy(
      final ProcessEngine engine,
      final String model) {

    engine
        .getRepositoryService()
        .createDeployment()
        .addString("model.bpmn", model)
        .deploy();

  }

  private static void runEveryJob(
      final ProcessEngine engine) {

    final var management = engine.getManagementService();
    for (int round = 0; round < 10; ++round) {
      management
          .createJobQuery()
          .withRetriesLeft()
          .list()
          .forEach(job -> {
            try {
              management.executeJob(job.getId());
            } catch (final RuntimeException e) {
              // the job stays, and the next round runs it again as the job executor does
            }
          });
    }

  }

  private static void runEveryJobUntilTheWorkflowEnds(
      final ProcessEngine engine) {

    runEveryJob(engine);
    assertEquals(0, engine.getRuntimeService().createProcessInstanceQuery().count(), "every workflow ended");

  }

  private static void runTheOnlyJobOf(
      final ProcessEngine engine,
      final String processInstanceId) {

    final var management = engine.getManagementService();
    management.executeJob(
        management.createJobQuery().processInstanceId(processInstanceId).singleResult().getId());

  }

  // --- the models ---

  private static String everyElement() throws IOException {

    try (var file = Camunda7TransactionBoundariesTest.class.getResourceAsStream(EVERY_ELEMENT)) {
      return new String(file.readAllBytes(), StandardCharsets.UTF_8);
    }

  }

  private static String withoutFlags(
      final String model) {

    return model.replaceAll(" camunda:async(Before|After)=\"true\"", "");

  }

  private static String process(
      final String elements) {

    return """
        <?xml version="1.0" encoding="UTF-8"?>
        <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" xmlns:camunda="http://camunda.org/schema/1.0/bpmn" id="Definitions_1" targetNamespace="http://bpmn.io/schema/bpmn">
          <bpmn:message id="Message_1" name="a-message" />
          <bpmn:process id="Process" isExecutable="true">
        %s
          </bpmn:process>
        </bpmn:definitions>
        """
        .formatted(elements);

  }

  /** Throws when it is asked the first time, like a service which is down for a moment. */
  public static class ADecisionWhichFailsOnce {

    private boolean failed;

    public boolean failsOnce() {

      if (!failed) {
        failed = true;
        throw new IllegalStateException("fails once, on purpose");
      }
      return true;

    }

  }

}
