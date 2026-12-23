package io.vanillabp.camunda7.deployment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import io.vanillabp.camunda7.TestCollaborators;
import io.vanillabp.camunda7.wiring.Camunda7TaskRegistry;
import io.vanillabp.integration.adapter.spi.workflowtask.BpmnTaskSpec;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskInvoker;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskWiring;
import io.vanillabp.integration.test.utils.CapturedOutput;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * What the start reads from an event which throws a message, and what it says where no method can
 * serve the event. {@code Camunda7MessageEventIT} runs such events on the engine.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7MessageEventWiringTest {

  private static final String MODULE = "loan-approval";

  private static final String PROCESS = "LoanApproval";

  private static final String FILE = "loan-approval.bpmn";

  private final WorkflowTaskWiring wiring = TestCollaborators.aCoreClaimingEveryProcess();

  private final WorkflowTaskInvoker invoker = mock(WorkflowTaskInvoker.class);

  /**
   * One event of the given kind, in a subprocess, next to a service task.
   */
  private static String model(
      final String kind,
      final String implementation) {

    return """
        <?xml version="1.0" encoding="UTF-8"?>
        <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:camunda="http://camunda.org/schema/1.0/bpmn" id="defs" targetNamespace="http://bpmn.io/schema/bpmn">
          <bpmn:process id="%s" isExecutable="true">
            <bpmn:serviceTask id="Activity_check" camunda:expression="${checkCredit}" />
            <bpmn:subProcess id="Sub">
              <bpmn:%s id="Event_Inform">
                <bpmn:messageEventDefinition id="Event_Inform_Def" %s />
              </bpmn:%s>
            </bpmn:subProcess>
          </bpmn:process>
        </bpmn:definitions>
        """
        .formatted(PROCESS, kind, implementation, kind);

  }

  private static BpmnModelInstance read(
      final String model) {

    return Bpmn.readModelFromStream(new ByteArrayInputStream(model.getBytes(StandardCharsets.UTF_8)));

  }

  private Collection<BpmnTaskSpec> deploy(
      final String model) {

    final var service = service(Map.of());
    final var parsed = read(model);
    final var context = service.prepareBpmn(MODULE, null, FILE, PROCESS, parsed);
    service.wireBpmn(MODULE, FILE, PROCESS, parsed, context);
    @SuppressWarnings("unchecked")
    final ArgumentCaptor<Collection<BpmnTaskSpec>> specs = ArgumentCaptor
        .forClass(Collection.class);
    verify(wiring).validateTaskWiring(anyString(), anyString(), anyString(), specs.capture());
    return specs.getValue();

  }

  private Camunda7DeploymentService service(
      final Map<String, String> versionsOfTheEngine) {

    return new Camunda7DeploymentService(
        "c7", AnEngineHolding.theseModels(PROCESS, versionsOfTheEngine), mock(
            Camunda7WorkflowProcessingLifecycle.class), TestCollaborators
                .builder()
                .workflowTaskWiring(wiring)
                .workflowTaskInvoker(invoker)
                .build(), registry);

  }

  private final Camunda7TaskRegistry registry = new Camunda7TaskRegistry();

  private static List<String> described(
      final Collection<BpmnTaskSpec> specs) {

    final var described = new ArrayList<String>();
    specs.forEach(spec -> described.add(spec.activityId()
        + "="
        + spec.taskDefinition()));
    return described;

  }

  @ParameterizedTest
  @CsvSource({
      "intermediateThrowEvent, expression", "intermediateThrowEvent, delegateExpression", "endEvent, expression", "endEvent, delegateExpression"
  })
  @DisplayName("The event is a task under its own id, with the expression as its task definition")
  public void anEventWithAnExpressionIsATask(
      final String kind,
      final String attribute) {

    final var specs = deploy(model(kind, "camunda:%s=\"${informTheCustomer}\"".formatted(attribute)));

    assertEquals(List.of("Activity_check=checkCredit", "Event_Inform=informTheCustomer"), described(specs));

  }

  @ParameterizedTest
  @CsvSource({
      "intermediateThrowEvent, 'Message throw event'", "endEvent, 'Message end event'"
  })
  @DisplayName("A topic ends the start, and the message calls the element an event")
  public void aTopicEndsTheStart(
      final String kind,
      final String calledInTheMessage) {

    final var refused = assertThrows(
        IllegalStateException.class,
        () -> deploy(model(kind, "camunda:type=\"external\" camunda:topic=\"mails\"")));

    final var message = refused.getMessage();
    assertTrue(message.startsWith(calledInTheMessage
        + " 'Event_Inform'"), message);
    assertTrue(message.contains("camunda:topic 'mails'"), message);
    assertTrue(message.contains("tasks.Event_Inform.implemented-externally=true"), message);

  }

  @Test
  @DisplayName("A topic which the application marked passes as a task of somebody else")
  public void aMarkedTopicPasses() {

    when(wiring.isImplementedExternally(any(), anyString(), anyString(), any())).thenReturn(true);

    assertEquals(
        List.of("Activity_check=checkCredit", "Event_Inform=mails"),
        described(deploy(model("endEvent", "camunda:type=\"external\" camunda:topic=\"mails\""))));

  }

  @Test
  @DisplayName("An expression VanillaBP cannot read ends the start, and the message calls the element an event")
  public void anUnreadableExpressionEndsTheStart() {

    final var refused = assertThrows(
        IllegalStateException.class,
        () -> deploy(model("endEvent", "camunda:expression=\"${a} and ${b}\"")));

    assertTrue(refused.getMessage().contains("of message end event 'Event_Inform'"), refused.getMessage());

  }

  @Test
  @DisplayName("A method with @TaskId needs a delegate expression, and the message names the event")
  public void anEventWhichHasToStayOpenNeedsADelegateExpression() {

    when(wiring.workflowTaskCompletesAsynchronously(anyString(), anyString(), anyString()))
        .thenAnswer(invocation -> "informTheCustomer".equals(invocation.getArgument(2)));

    final var refused = assertThrows(
        IllegalStateException.class,
        () -> deploy(model("intermediateThrowEvent", "camunda:expression=\"${informTheCustomer}\"")));

    assertTrue(refused.getMessage().contains("the element 'Event_Inform'"), refused.getMessage());
    assertTrue(refused.getMessage().contains("'camunda:delegateExpression'"), refused.getMessage());

  }

  @ParameterizedTest
  @CsvSource({
      "''", "'camunda:class=\"com.example.Mailer\"'"
  })
  @DisplayName("An event without an expression is no task, and a method naming it by its id is told why")
  public void anEventWithoutAnExpressionIsNoTask(
      final String implementation,
      final CapturedOutput output) {

    when(invoker.workflowTaskHandlerExists(MODULE, PROCESS, "Event_Inform")).thenReturn(true);

    assertEquals(
        List.of("Activity_check=checkCredit"),
        described(deploy(model("intermediateThrowEvent", implementation))));

    final var logged = output.getAllOfThisTest();
    assertTrue(logged.contains("names the message throw event 'Event_Inform'"), logged);
    assertTrue(logged.contains("on the bpmn:messageEventDefinition"), logged);

  }

  @Test
  @DisplayName("An event with an expression and without a method is named, because 2.0 started with it")
  public void anEventWithoutAMethodIsNamed(
      final CapturedOutput output) {

    when(invoker.workflowTaskHandlerExists(MODULE, PROCESS, "checkCredit")).thenReturn(true);

    deploy(model("endEvent", "camunda:expression=\"${mailer.send()}\""));

    final var logged = output.getAllOfThisTest();
    assertTrue(logged.contains("the message end event 'Event_Inform'"), logged);
    assertTrue(logged.contains("VanillaBP 2.0 did not read such an event"), logged);
    assertTrue(logged.contains("tasks.Event_Inform.implemented-externally=true"), logged);
    assertFalse(logged.contains("'Activity_check'"), logged);

  }

  @Test
  @DisplayName("An event a method serves by its id is not named")
  public void anEventServedByItsIdIsNotNamed(
      final CapturedOutput output) {

    when(invoker.workflowTaskHandlerExists(MODULE, PROCESS, "Event_Inform")).thenReturn(true);

    deploy(model("endEvent", "camunda:expression=\"${informTheCustomer}\""));

    assertFalse(output.getAllOfThisTest().contains("VanillaBP 2.0"), output.getAllOfThisTest());

  }

  @Test
  @DisplayName("An event nobody names and which has no expression is not mentioned")
  public void anEventNobodyNamesIsNotMentioned(
      final CapturedOutput output) {

    deploy(model("intermediateThrowEvent", ""));

    assertFalse(output.getAllOfThisTest().contains("Event_Inform"), output.getAllOfThisTest());

  }

  @Test
  @DisplayName("A held version with an event this adapter refuses today still has its other tasks served")
  public void aHeldVersionLosesOnlyTheEvent(
      final CapturedOutput output) {

    // version 2.0 deployed such a model without a word, and its workflows still run
    final var heldModel = model("intermediateThrowEvent", "camunda:type=\"external\" camunda:topic=\"mails\"");
    final var service = service(Map.of("3", heldModel));
    registry.registerProcess(MODULE, PROCESS, PROCESS);

    final var tasks = registry.tasksOf(MODULE, PROCESS, "definition-3", () -> read(heldModel));
    assertTrue(tasks.isTaskDefinitionName("checkCredit"), "a workflow of that version finds its service task");
    assertFalse(tasks.isTaskDefinitionName("mails"));

    final var specs = new ArrayList<BpmnTaskSpec>();
    assertDoesNotThrow(
        () -> specs
            .addAll(service.processVersionCatalogOf(MODULE, PROCESS).tasksOfVersion(MODULE, PROCESS, "3")));
    assertEquals(List.of("Activity_check=checkCredit"), described(specs));
    assertTrue(
        output.getAllOfThisTest().contains("message throw event 'Event_Inform'"),
        output.getAllOfThisTest());

  }

  @Test
  @DisplayName("The report about a held version covers the event")
  public void theReportAboutAHeldVersionCoversTheEvent() {

    final var service = service(Map.of(
        "3", model("endEvent", "camunda:expression=\"${informTheCustomer}\"")));

    assertEquals(
        List.of("Activity_check=checkCredit", "Event_Inform=informTheCustomer"),
        described(service.processVersionCatalogOf(MODULE, PROCESS).tasksOfVersion(MODULE, PROCESS, "3")));

  }

}
