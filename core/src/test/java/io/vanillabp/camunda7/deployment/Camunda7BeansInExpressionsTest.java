package io.vanillabp.camunda7.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.runtime.ProcessInstanceQuery;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import io.vanillabp.camunda7.Camunda7ProcessingContext;
import io.vanillabp.camunda7.TestCollaborators;
import io.vanillabp.camunda7.wiring.Camunda7TaskRegistry;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskInvoker;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskWiring;
import io.vanillabp.integration.test.utils.CapturedOutput;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * Which expressions of a model name a bean, and which only look like it. Whether the start of an
 * application ends over it, and what happens to a workflow, is {@code Camunda7BeansInExpressionsIT}.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7BeansInExpressionsTest {

  private static final String MODULE = "loan-approval";

  private static final String PROCESS = "LoanApproval";

  private static final String OLD_ID = "loan_approval";

  private static String xml(
      final String bpmnProcessId,
      final String processAttributes,
      final String content,
      final String beside) {

    return """
        <?xml version="1.0" encoding="UTF-8"?>
        <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:camunda="http://camunda.org/schema/1.0/bpmn" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance" id="defs" targetNamespace="http://bpmn.io/schema/bpmn">
          %s
          <bpmn:process id="%s" isExecutable="true" %s>
        %s
          </bpmn:process>
        </bpmn:definitions>
        """
        .formatted(beside, bpmnProcessId, processAttributes, content);

  }

  private static BpmnModelInstance modelOf(
      final String xml) {

    return Bpmn.readModelFromStream(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));

  }

  private static BpmnModelInstance model(
      final String content) {

    return modelOf(xml(PROCESS, "", content, ""));

  }

  /**
   * An application with the one bean <code>office</code>, a method for the task definition
   * <code>review</code>, one for the element <code>ByItsId</code>, and the shared attribute
   * <code>shared</code>. Beans of all these names exist, so only the other answers keep them out.
   */
  private static List<String> beansNamedBy(
      final BpmnModelInstance model) {

    return Camunda7BeansInExpressions
        .in(
            model,
            PROCESS,
            List.of(),
            Camunda7BeansInExpressionsTest::theBeanNamed,
            (
                taskDefinition,
                elementId) -> "review".equals(taskDefinition) || "ByItsId".equals(elementId),
            Camunda7BeansInExpressionsTest::sharedAmong)
        .stream()
        .map(bean -> "%s: %s".formatted(bean.elementId(), bean.name()))
        .toList();

  }

  private static Optional<Class<?>> theBeanNamed(
      final String name) {

    return Set.of("office", "review", "shared", "item", "mapped", "execution", "loopCounter").contains(name)
        ? Optional.of(String.class)
        : Optional.empty();

  }

  private static Collection<String> sharedAmong(
      final Collection<String> names) {

    return names.stream().filter("shared"::equals).toList();

  }

  @ParameterizedTest
  @ValueSource(strings = {
      // what a task calls, and nothing of the application answers it
      "<bpmn:serviceTask id='E' camunda:expression='${office.call()}' />", "<bpmn:serviceTask id='E' camunda:delegateExpression='${office}' />", "<bpmn:sendTask id='E' camunda:expression='#{office}' />", "<bpmn:businessRuleTask id='E' camunda:decisionRef='${office.rule()}' />", "<bpmn:serviceTask id='E' camunda:type='external' camunda:topic='${office.topic()}' camunda:taskPriority='1' />", "<bpmn:serviceTask id='E' camunda:class='a.B' camunda:jobPriority='${office.priority()}' />", "<bpmn:serviceTask id='E' camunda:class='a.B'><bpmn:extensionElements><camunda:field name='f'><camunda:expression>${office.x}</camunda:expression></camunda:field></bpmn:extensionElements></bpmn:serviceTask>", "<bpmn:serviceTask id='E' camunda:class='a.B'><bpmn:extensionElements><camunda:failedJobRetryTimeCycle>${office.cycle()}</camunda:failedJobRetryTimeCycle></bpmn:extensionElements></bpmn:serviceTask>",
      // listeners, mappings and scripts
      "<bpmn:task id='E'><bpmn:extensionElements><camunda:executionListener event='end' expression='${office.log(execution)}' /></bpmn:extensionElements></bpmn:task>", "<bpmn:userTask id='E'><bpmn:extensionElements><camunda:taskListener event='create' delegateExpression='${office}' /></bpmn:extensionElements></bpmn:userTask>", "<bpmn:task id='E'><bpmn:extensionElements><camunda:inputOutput><camunda:inputParameter name='x'>at ${office.place()}</camunda:inputParameter></camunda:inputOutput></bpmn:extensionElements></bpmn:task>", "<bpmn:task id='E'><bpmn:extensionElements><camunda:inputOutput><camunda:outputParameter name='x'><camunda:map><camunda:entry key='${office.key()}'>1</camunda:entry></camunda:map></camunda:outputParameter></camunda:inputOutput></bpmn:extensionElements></bpmn:task>", "<bpmn:task id='E'><bpmn:extensionElements><camunda:inputOutput><camunda:inputParameter name='x'><camunda:list><camunda:value>${office.key()}</camunda:value></camunda:list></camunda:inputParameter></camunda:inputOutput></bpmn:extensionElements></bpmn:task>", "<bpmn:scriptTask id='E' scriptFormat='groovy'><bpmn:script>${office.script()}</bpmn:script></bpmn:scriptTask>", "<bpmn:scriptTask id='E' scriptFormat='groovy' camunda:resource='${office.script()}' />",
      // user tasks
      "<bpmn:userTask id='E' camunda:assignee='${office.clerk()}' />", "<bpmn:userTask id='E' camunda:candidateGroups='a,${office.group()}' />", "<bpmn:userTask id='E' camunda:dueDate='${office.due()}' />", "<bpmn:userTask id='E' name='Call ${office.clerk()}' />", "<bpmn:userTask id='E'><bpmn:documentation>Call ${office.clerk()}</bpmn:documentation></bpmn:userTask>", "<bpmn:userTask id='E'><bpmn:humanPerformer><bpmn:resourceAssignmentExpression><bpmn:formalExpression>${office.clerk()}</bpmn:formalExpression></bpmn:resourceAssignmentExpression></bpmn:humanPerformer></bpmn:userTask>",
      // call activities
      "<bpmn:callActivity id='E' calledElement='${office.process()}' />", "<bpmn:callActivity id='E' calledElement='x'><bpmn:extensionElements><camunda:in businessKey='${office.key()}' /></bpmn:extensionElements></bpmn:callActivity>", "<bpmn:callActivity id='E' calledElement='x'><bpmn:extensionElements><camunda:in sourceExpression='${office.key()}' target='y' /></bpmn:extensionElements></bpmn:callActivity>",
      // events and conditions
      "<bpmn:intermediateCatchEvent id='E'><bpmn:timerEventDefinition id='D'><bpmn:timeDuration xsi:type='bpmn:tFormalExpression'>${office.wait()}</bpmn:timeDuration></bpmn:timerEventDefinition></bpmn:intermediateCatchEvent>", "<bpmn:intermediateCatchEvent id='E'><bpmn:conditionalEventDefinition id='D'><bpmn:condition xsi:type='bpmn:tFormalExpression'>${office.open()}</bpmn:condition></bpmn:conditionalEventDefinition></bpmn:intermediateCatchEvent>", "<bpmn:task id='A' /><bpmn:task id='B' /><bpmn:sequenceFlow id='E' sourceRef='A' targetRef='B'><bpmn:conditionExpression xsi:type='bpmn:tFormalExpression'>${amount &gt; 1 and office.open()}</bpmn:conditionExpression></bpmn:sequenceFlow>", "<bpmn:task id='E'><bpmn:multiInstanceLoopCharacteristics camunda:collection='${office.all()}' camunda:elementVariable='one' /></bpmn:task>", "<bpmn:task id='E'><bpmn:multiInstanceLoopCharacteristics id='M'><bpmn:loopCardinality xsi:type='bpmn:tFormalExpression'>${office.size()}</bpmn:loopCardinality></bpmn:multiInstanceLoopCharacteristics></bpmn:task>",
      // an element inside another one
      "<bpmn:subProcess id='S'><bpmn:serviceTask id='E' camunda:expression='${office.call()}' /></bpmn:subProcess>"
  })
  @DisplayName("A bean is found at every place where the engine evaluates an expression")
  public void aBeanIsFoundAtEveryPlace(
      final String content) {

    assertEquals(List.of("E: office"), beansNamedBy(model(content.replace('\'', '"'))));

  }

  @ParameterizedTest
  @ValueSource(strings = {
      // a method answers
      "<bpmn:serviceTask id='E' camunda:expression='${review}' />", "<bpmn:serviceTask id='E' camunda:delegateExpression='#{ review }' />", "<bpmn:serviceTask id='ByItsId' camunda:expression='${office}' />", "<bpmn:task id='E'><bpmn:extensionElements><camunda:executionListener event='end' expression='${review}' /></bpmn:extensionElements></bpmn:task>", "<bpmn:userTask id='E' camunda:formKey='${office}' />",
      // a process variable answers
      "<bpmn:userTask id='E' camunda:assignee='${shared.clerk}' />", "<bpmn:task id='E'><bpmn:multiInstanceLoopCharacteristics camunda:collection='${shared}' camunda:elementVariable='item'><bpmn:completionCondition xsi:type='bpmn:tFormalExpression'>${item.last or loopCounter > 3}</bpmn:completionCondition></bpmn:multiInstanceLoopCharacteristics></bpmn:task>", "<bpmn:task id='E' name='${office}'><bpmn:extensionElements><camunda:inputOutput><camunda:outputParameter name='mapped'>1</camunda:outputParameter></camunda:inputOutput></bpmn:extensionElements></bpmn:task><bpmn:userTask id='F' camunda:assignee='${mapped}' />",
      // the engine answers
      "<bpmn:userTask id='E' camunda:assignee='${execution.id}' />",
      // not a name the engine asks for
      "<bpmn:userTask id='E' camunda:assignee='office' />", "<bpmn:userTask id='E' camunda:assignee='${shared.office}' />", "<bpmn:userTask id='E' camunda:assignee='${shared.get(\"office\")}' />", "<bpmn:userTask id='E' camunda:assignee='${unknown.office()}' />",
      // text the engine does not evaluate
      "<bpmn:task id='E'><bpmn:documentation>${office.call()}</bpmn:documentation></bpmn:task>", "<bpmn:task id='E'><bpmn:extensionElements><camunda:properties><camunda:property name='x' value='${office}' /></camunda:properties></bpmn:extensionElements></bpmn:task>", "<bpmn:scriptTask id='E' scriptFormat='groovy'><bpmn:script>println \"${office}\"</bpmn:script></bpmn:scriptTask>",
      // nothing the engine could parse either, and its own message is the better one
      "<bpmn:userTask id='E' camunda:assignee='${office.}' />"
  })
  @DisplayName("A name which something else answers is no bean, and neither is a text nobody evaluates")
  public void aNameSomethingElseAnswersIsNoBean(
      final String content) {

    assertEquals(
        List.of(),
        beansNamedBy(model(content.replace("\"", "&quot;").replace('\'', '"'))));

  }

  @Test
  @DisplayName("A method answers the name of its task, but not what an expression makes of that name")
  public void aMethodAnswersOnlyTheNameOfItsTask() {

    assertEquals(
        List.of("E: review", "ByItsId: office"),
        beansNamedBy(model("""
            <bpmn:serviceTask id="E" camunda:expression="${review.now()}" />
            <bpmn:serviceTask id="ByItsId" camunda:expression="${office.call()}" />
            """)));

  }

  @Test
  @DisplayName("The names beside the process and its own attributes are read as well")
  public void whatStandsBesideTheProcessIsRead() {

    final var beside = """
        <bpmn:message id="M" name="${office.message()}" />
        <bpmn:signal id="S" name="${office.signal()}" />
        <bpmn:error id="R" errorCode="1" camunda:errorMessage="${office.error()}" />
        """;
    final var content = """
        <bpmn:startEvent id="Start" />
        <bpmn:receiveTask id="Receive" messageRef="M" />
        <bpmn:intermediateThrowEvent id="Throw"><bpmn:signalEventDefinition id="D1" signalRef="S" /></bpmn:intermediateThrowEvent>
        <bpmn:endEvent id="End"><bpmn:errorEventDefinition id="D2" errorRef="R" /></bpmn:endEvent>
        """;

    assertEquals(
        List.of(PROCESS
            + ": office", "Receive: office", "Throw: office", "End: office"),
        beansNamedBy(modelOf(xml(PROCESS, "camunda:candidateStarterUsers=\"${office.clerks()}\"", content, beside))));

  }

  @Test
  @DisplayName("Only the process asked about is read")
  public void onlyTheProcessAskedAboutIsRead() {

    assertEquals(
        List.of(),
        beansNamedBy(modelOf(xml(
            "OtherProcess", "", "<bpmn:serviceTask id=\"E\" camunda:expression=\"${office}\" />", ""))));

  }

  private static List<String> beansOfTheDecision(
      final String fileLanguage,
      final String inputExpression,
      final String outputEntry) {

    final var dmn = """
        <?xml version="1.0" encoding="UTF-8"?>
        <definitions xmlns="https://www.omg.org/spec/DMN/20191111/MODEL/" xmlns:camunda="http://camunda.org/schema/1.0/dmn" id="defs" name="d" namespace="http://vanillabp.io/test" %s>
          <decision id="rating" name="Rating">
            <decisionTable id="table">
              <input id="input" camunda:inputVariable="mapped">
                <inputExpression id="read" typeRef="string" %s
              </input>
              <output id="output" name="result" typeRef="string" />
              <rule id="rule">
                <inputEntry id="entry"><text>"A"</text></inputEntry>
                <outputEntry id="written" %s
              </rule>
            </decisionTable>
          </decision>
        </definitions>
        """
        .formatted(
            fileLanguage,
            inputExpression.formatted("</inputExpression>"),
            outputEntry.formatted("</outputEntry>"));
    return Camunda7BeansInExpressions
        .inDecisions(
            dmn.getBytes(StandardCharsets.UTF_8),
            List.of(model(
                "<bpmn:serviceTask id=\"E\" camunda:class=\"a.B\" camunda:resultVariable=\"item\" />")),
            Camunda7BeansInExpressionsTest::theBeanNamed,
            Camunda7BeansInExpressionsTest::sharedAmong)
        .stream()
        .map(bean -> "%s: %s in %s".formatted(bean.elementId(), bean.name(), bean.expression()))
        .toList();

  }

  @Test
  @DisplayName("A decision names a bean only in JUEL")
  public void aDecisionNamesABeanInJuel() {

    assertEquals(
        List.of("read: office in ${office.rating()}", "written: office in ${office.next()}"),
        beansOfTheDecision(
            "",
            "expressionLanguage=\"juel\"><text>office.rating()</text>%s",
            "expressionLanguage=\"juel\"><text>${office.next()}</text>%s"));
    assertEquals(
        List.of("read: office in ${office.rating()}"),
        beansOfTheDecision(
            "expressionLanguage=\"juel\"",
            "><text>office.rating()</text>%s",
            "expressionLanguage=\"feel\"><text>office</text>%s"));
    assertEquals(
        List.of(),
        beansOfTheDecision("", "><text>office</text>%s", "><text>\"office\"</text>%s"));
    // a shared attribute, the variable of the input and one the model writes
    assertEquals(
        List.of(),
        beansOfTheDecision(
            "",
            "expressionLanguage=\"juel\"><text>shared + item</text>%s",
            "expressionLanguage=\"juel\"><text>mapped</text>%s"));

  }

  /**
   * Prepares, wires and deploys one process, up to the point where the decisions are read.
   */
  private static Camunda7DeploymentService serviceFor(
      final WorkflowTaskWiring core) {

    final var service = new Camunda7DeploymentService(
        "c7", null, mock(Camunda7WorkflowProcessingLifecycle.class), TestCollaborators
            .builder()
            .workflowTaskWiring(core)
            .build(), new Camunda7TaskRegistry());
    service.setClassOfTheBeanOutOfReach(Camunda7BeansInExpressionsTest::theBeanNamed);
    return service;

  }

  @Test
  @DisplayName("A process nobody claims is not refused, but the start says that its beans are out of reach")
  public void anUnclaimedProcessIsNotRefused(
      final CapturedOutput output) {

    final var core = mock(WorkflowTaskWiring.class);
    final var service = serviceFor(core);
    final var model = model("<bpmn:serviceTask id=\"E\" camunda:expression=\"${office.call()}\" />");
    final var context = service.prepareBpmn(MODULE, null, "file.bpmn", PROCESS, model);

    service.wireBpmn(MODULE, "file.bpmn", PROCESS, model, context);
    // there is no engine behind this service, so the deployment ends after the checks
    assertThrows(NullPointerException.class, () -> service.deployResources(MODULE, context));

    final var logged = output.getAllOfThisTest();
    assertTrue(logged.contains("BPMN process 'LoanApproval' (workflow module 'loan-approval') is claimed by no"),
        logged);
    assertTrue(logged.contains("element 'E': the expression '${office.call()}' names the bean 'office'"), logged);
    assertTrue(logged.contains("'vanillabp.adapters.c7.beans-in-expressions: true'"), logged);

  }

  @Test
  @DisplayName("A decision which names a bean ends the deployment before anything is deployed")
  public void aDecisionNamingABeanEndsTheDeployment() {

    final var core = TestCollaborators.aCoreClaimingEveryProcess();
    final var service = serviceFor(core);
    final var model = model("<bpmn:startEvent id=\"Start\" />");
    final var context = service.prepareBpmn(MODULE, null, "file.bpmn", PROCESS, model);
    context.addDecision("rating.dmn",
        """
            <?xml version="1.0" encoding="UTF-8"?>
            <definitions xmlns="https://www.omg.org/spec/DMN/20191111/MODEL/" id="defs" name="d" namespace="http://vanillabp.io/test">
              <decision id="rating" name="Rating">
                <literalExpression id="literal" expressionLanguage="juel"><text>${office.rating()}</text></literalExpression>
              </decision>
            </definitions>
            """
            .getBytes(StandardCharsets.UTF_8));

    final var refused = assertThrows(IllegalStateException.class, () -> service.deployResources(MODULE, context));

    final var message = refused.getMessage();
    assertTrue(message.startsWith("Workflow module 'loan-approval' has expressions which name Spring beans"), message);
    assertTrue(message.contains("DMN file 'rating.dmn':"), message);
    assertTrue(message.contains("element 'literal'"), message);

  }

  private static final String CALLED = "<bpmn:userTask id=\"Called_task\" camunda:assignee=\"${office.clerk}\" />";

  /**
   * Runs the files of a workflow module through the deployment, in the given order. Each holds one
   * process, named like the file.
   *
   * @return The refusal, empty where all checks passed. There is no engine behind the service, so
   *         the deployment then ends at the engine
   */
  private static String theRefusalOf(
      final WorkflowTaskWiring core,
      final List<Map.Entry<String, String>> files) {

    final var service = serviceFor(core);
    Camunda7ProcessingContext context = null;
    for (final var file : files) {
      final var bpmnProcessId = file.getKey();
      final var filename = "%s.bpmn".formatted(bpmnProcessId);
      final var model = modelOf(xml(bpmnProcessId, "", file.getValue(), "<bpmn:signal id=\"S\" name=\"s\" />"));
      context = service.prepareBpmn(MODULE, context, filename, bpmnProcessId, model);
      service.wireBpmn(MODULE, filename, bpmnProcessId, model, context);
    }
    final var everyFile = context;
    final var failure = assertThrows(RuntimeException.class, () -> service.deployResources(MODULE, everyFile));
    return failure instanceof IllegalStateException
        ? failure.getMessage()
        : "";

  }

  /**
   * Two files in both orders. The files arrive one after the other, and the order must not decide.
   */
  private static void inBothOrders(
      final WorkflowTaskWiring core,
      final String firstProcess,
      final java.util.function.Consumer<String> check) {

    final var first = Map.entry("First", firstProcess);
    final var second = Map.entry("Second", CALLED);
    check.accept(theRefusalOf(core, List.of(first, second)));
    check.accept(theRefusalOf(core, List.of(second, first)));

  }

  @Test
  @DisplayName("A variable which the caller hands over is no bean, although the caller stands in another file")
  public void aVariableOfTheCallerInAnotherFile() {

    inBothOrders(
        TestCollaborators.aCoreClaimingEveryProcess(),
        """
            <bpmn:callActivity id="Call" calledElement="Second">
              <bpmn:extensionElements><camunda:in source="a" target="office" /></bpmn:extensionElements>
            </bpmn:callActivity>
            """,
        refusal -> assertEquals("", refusal));

  }

  @Test
  @DisplayName("The payload of a signal thrown in another file is no bean")
  public void thePayloadOfASignalInAnotherFile() {

    inBothOrders(
        TestCollaborators.aCoreClaimingEveryProcess(),
        """
            <bpmn:intermediateThrowEvent id="Throw">
              <bpmn:signalEventDefinition id="D" signalRef="S">
                <bpmn:extensionElements><camunda:in source="a" target="office" /></bpmn:extensionElements>
              </bpmn:signalEventDefinition>
            </bpmn:intermediateThrowEvent>
            """,
        refusal -> assertEquals("", refusal));

  }

  @Test
  @DisplayName("Where a caller hands over all variables, the attributes its aggregate shares are no beans")
  public void everyVariableOfTheCaller() {

    final var core = TestCollaborators.aCoreClaimingEveryProcess();
    // only the aggregate of the caller has the attribute
    when(core.declaredTypesOfWorkflowAggregatePaths(eq(MODULE), eq("First"), any(), any()))
        .thenAnswer(question -> question
            .<Collection<String>>getArgument(2)
            .contains("office")
                ? Map.of("office", String.class)
                : Map.of());

    inBothOrders(
        core,
        """
            <bpmn:callActivity id="Call" calledElement="Second">
              <bpmn:extensionElements><camunda:in variables="all" /></bpmn:extensionElements>
            </bpmn:callActivity>
            """,
        refusal -> assertEquals("", refusal));
    // without the mapping the attribute stays with the caller
    inBothOrders(
        core,
        "<bpmn:callActivity id=\"Call\" calledElement=\"Second\" />",
        refusal -> assertTrue(refusal.contains("element 'Called_task'"), refusal));

  }

  @Test
  @DisplayName("One message names the beans of every file")
  public void everyFileIsNamedAtOnce() {

    inBothOrders(
        TestCollaborators.aCoreClaimingEveryProcess(),
        "<bpmn:userTask id=\"Another_task\" camunda:assignee=\"${office.boss}\" />",
        refusal -> {
          assertTrue(refusal.contains("BPMN process 'First' (file 'First.bpmn'):\n  - element 'Another_task'"),
              refusal);
          assertTrue(refusal.contains("BPMN process 'Second' (file 'Second.bpmn'):\n  - element 'Called_task'"),
              refusal);
        });

  }

  /**
   * An adapter whose engine holds one version of a process which nothing is deployed under any
   * more.
   *
   * @param running How many workflows run on that version
   */
  private static Camunda7DeploymentService adapterHolding(
      final String content,
      final long running) {

    final var core = mock(WorkflowTaskWiring.class);
    when(core.taskWiringOfProcessesNobodyDeployed(MODULE)).thenReturn(Map.of(OLD_ID, List.<String>of("review")));
    final var invoker = mock(WorkflowTaskInvoker.class);
    when(invoker.workflowTaskHandlerExists(MODULE, OLD_ID, "review")).thenReturn(true);
    final var query = mock(ProcessInstanceQuery.class, RETURNS_SELF);
    when(query.count()).thenReturn(running);
    final var runtime = mock(RuntimeService.class);
    when(runtime.createProcessInstanceQuery()).thenReturn(query);
    final var service = new Camunda7DeploymentService(
        "c7", AnEngineHolding.theseModels(OLD_ID, Map.of("1", xml(OLD_ID, "", content, ""))), mock(
            Camunda7WorkflowProcessingLifecycle.class), TestCollaborators
                .builder()
                .workflowTaskWiring(core)
                .workflowTaskInvoker(invoker)
                .build(), new Camunda7TaskRegistry());
    service.setRuntimeService(runtime);
    service.setClassOfTheBeanOutOfReach(Camunda7BeansInExpressionsTest::theBeanNamed);
    return service;

  }

  private static final String THE_WARNING = "names Spring beans in its expressions";

  @Test
  @DisplayName("A held version which names a bean is a warning while workflows run on it, and only then")
  public void aHeldVersionIsAWarningWhileWorkflowsRunOnIt(
      final CapturedOutput output) {

    final var content = "<bpmn:serviceTask id=\"E\" camunda:expression=\"${office.call()}\" />";

    adapterHolding(content, 0L).startWorkflowProcessing(MODULE, new Camunda7ProcessingContext(MODULE));
    assertFalse(output.getAllOfThisTest().contains(THE_WARNING), "nothing runs on it, so it can do no harm");

    adapterHolding(content, 2L).startWorkflowProcessing(MODULE, new Camunda7ProcessingContext(MODULE));
    final var logged = output.getAllOfThisTest();
    assertTrue(
        logged.contains("Version '1' of BPMN process 'loan_approval' (workflow module 'loan-approval') "
            + THE_WARNING
            + ", and 2 workflows still run on it"),
        logged);
    assertTrue(logged.contains("element 'E'"), logged);

  }

  @Test
  @DisplayName("A variable which a model of this boot hands over is no bean for a held version either")
  public void aHeldVersionGetsAVariableOfThisBoot(
      final CapturedOutput output) {

    final var context = new Camunda7ProcessingContext(MODULE);
    context.addResource("caller.bpmn", model("""
        <bpmn:callActivity id="Call" calledElement="loan_approval">
          <bpmn:extensionElements><camunda:in source="a" target="office" /></bpmn:extensionElements>
        </bpmn:callActivity>
        """));

    adapterHolding("<bpmn:userTask id=\"E\" camunda:assignee=\"${office.clerk}\" />", 2L)
        .startWorkflowProcessing(MODULE, context);

    assertFalse(output.getAllOfThisTest().contains(THE_WARNING));

  }

  @Test
  @DisplayName("A held version whose task a method serves is no finding, although a bean has the same name")
  public void aHeldVersionServedByAMethodIsNoFinding(
      final CapturedOutput output) {

    adapterHolding("<bpmn:serviceTask id=\"E\" camunda:expression=\"${review}\" />", 2L)
        .startWorkflowProcessing(MODULE, new Camunda7ProcessingContext(MODULE));

    assertFalse(output.getAllOfThisTest().contains(THE_WARNING));

  }

  @Test
  @DisplayName("Where the number of workflows is not known, the warning says that some may run")
  public void theWarningCopesWithAnUnknownNumber() {

    final var beans = List.of(new Camunda7BeansInExpressions.NamedBean("E", "${office}", "office", String.class));

    assertTrue(
        Camunda7BeansInExpressions
            .warningAboutAHeldVersion(beans, "1", PROCESS, MODULE, "c7", null)
            .contains("and workflows may still run on it"));
    assertTrue(
        Camunda7BeansInExpressions
            .warningAboutAHeldVersion(beans, "1", PROCESS, MODULE, "c7", 1L)
            .contains("and 1 workflow still runs on it"));

  }

}
