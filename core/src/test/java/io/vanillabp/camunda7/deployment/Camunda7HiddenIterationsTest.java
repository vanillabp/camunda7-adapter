package io.vanillabp.camunda7.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.camunda.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.camunda7.RecordingScoping;
import io.vanillabp.camunda7.TestCollaborators;
import io.vanillabp.camunda7.deployment.Camunda7HiddenIterations.HiddenIteration;
import io.vanillabp.camunda7.wiring.Camunda7CallActivities;
import io.vanillabp.camunda7.wiring.Camunda7TaskRegistry;
import io.vanillabp.integration.adapter.spi.NameClashAvoidance;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskWiring;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * Which pairs of processes the start names, because both use one element id for a multi-instance
 * element. What a method gets in such a case is in
 * {@code Camunda7MultiInstancesAcrossCallActivitiesTest}.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7HiddenIterationsTest {

  private static final String MODULE = "orders";

  /** The one process of these models with a workflow aggregate of its own. */
  private static final String WITH_ITS_OWN_AGGREGATE = "Billing";

  @Test
  @DisplayName("A caller and the process it calls are named once, with every id they share")
  public void aPairIsNamedOnceWithEveryId() {

    assertEquals(
        List.of(new HiddenIteration("Order", "Delivery", Set.of("round", "parcel"))),
        hiddenIn(
            process("Order", iteration("round", iteration("parcel", call("First", "Delivery") + call("Second",
                "Delivery")))),
            process("Delivery", iteration("round", "") + iteration("parcel", ""))));

  }

  @Test
  @DisplayName("A caller is also named where another process is in between")
  public void aCallerIsNamedThroughAnotherProcess() {

    assertEquals(
        List.of(new HiddenIteration("Order", "Packing", Set.of("round"))),
        hiddenIn(
            process("Order", iteration("round", call("Deliver", "Delivery"))),
            process("Delivery", call("Pack", "Packing")),
            process("Packing", iteration("round", ""))));

  }

  @Test
  @DisplayName("Where three processes in a row use one id, each of them hides the one before it")
  public void onlyNeighboursAreNamed() {

    assertEquals(
        List
            .of(
                new HiddenIteration("Order", "Delivery", Set.of("round")),
                new HiddenIteration("Delivery", "Packing", Set.of("round"))),
        hiddenIn(
            process("Order", iteration("round", call("Deliver", "Delivery"))),
            process("Delivery", iteration("round", call("Pack", "Packing"))),
            process("Packing", iteration("round", ""))));

  }

  @Test
  @DisplayName("Nothing is said where no task can be in both iterations")
  public void nothingIsSaidWhereNoIterationIsHidden() {

    assertEquals(
        List.of(),
        hiddenIn(
            // the call is next to the iteration and not inside of it
            process("Order", iteration("round", "") + call("Deliver", "Delivery")),
            process("Delivery", iteration("round", ""))),
        "the caller does not iterate over the call");
    assertEquals(
        List.of(),
        hiddenIn(
            process("Order", iteration("round", call("Bill", WITH_ITS_OWN_AGGREGATE))),
            process(WITH_ITS_OWN_AGGREGATE, iteration("round", ""))),
        "a process with a workflow aggregate of its own never hears about the iteration of its caller");
    assertEquals(
        List.of(),
        hiddenIn(
            process("Order", iteration("round", call("Deliver", "${processToCall}"))),
            process("Delivery", iteration("round", ""))),
        "nobody knows which process an expression will name");
    assertEquals(
        List.of(),
        hiddenIn(process("Order", iteration("round", call("Deliver", "OfAnotherModule")))),
        "the model of the called process is not here");

  }

  @Test
  @DisplayName("A process which calls itself is not named, and a circle of calls comes to an end")
  public void aProcessWhichCallsItselfIsNotNamed() {

    assertEquals(
        List.of(),
        hiddenIn(process("Order", iteration("round", call("Again", "Order")))));
    assertEquals(
        List
            .of(
                new HiddenIteration("Order", "Delivery", Set.of("round")),
                new HiddenIteration("Delivery", "Order", Set.of("round"))),
        hiddenIn(
            process("Order", iteration("round", call("Deliver", "Delivery"))),
            process("Delivery", iteration("round", call("Reorder", "Order")))));

  }

  @Test
  @DisplayName("The start warns about the pair, with the ids the application knows")
  public void theStartWarnsAboutThePair() {

    final var configuration = new StandaloneInMemProcessEngineConfiguration();
    configuration.setJdbcUrl("jdbc:h2:mem:hidden-iterations;DB_CLOSE_DELAY=-1");
    configuration.setJobExecutorActivate(false);
    configuration.setHistoryTimeToLive("P1D");
    final var engine = configuration.buildProcessEngine();
    final var logWatcher = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
    logWatcher.start();
    final var adapterLog = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory
        .getLogger(Camunda7DeploymentService.class);
    adapterLog.addAppender(logWatcher);
    try {
      final var service = new Camunda7DeploymentService(
          "c7", engine.getRepositoryService(), mock(Camunda7WorkflowProcessingLifecycle.class), TestCollaborators
              .builder()
              .workflowTaskWiring(core())
              .scoping(new RecordingScoping(NameClashAvoidance.USE_PREFIX))
              .build(), new Camunda7TaskRegistry());
      service.setRuntimeService(engine.getRuntimeService());
      // two files, and the caller comes first
      var context = service
          .prepareBpmn(
              MODULE, null, "order.bpmn", "Order", process("Order", iteration("round", call("Deliver", "Delivery"))));
      context = service
          .prepareBpmn(MODULE, context, "delivery.bpmn", "Delivery", process("Delivery", iteration("round", "")));

      service.deployResources(MODULE, context);

      assertTrue(
          context
              .getResourcesByFilename()
              .get("order.bpmn")
              .getModelElementById("Order") == null,
          "the engine knows the process under another id");
    } finally {
      adapterLog.detachAppender(logWatcher);
      engine.close();
    }

    final var warnings = logWatcher.list
        .stream()
        .filter(event -> event.getLevel() == ch.qos.logback.classic.Level.WARN)
        .map(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
        .filter(message -> message.contains("multi-instance element"))
        .toList();
    assertEquals(1, warnings.size(), warnings::toString);
    final var warning = warnings.getFirst();
    assertTrue(
        warning
            .startsWith(
                "Camunda7[c7]: the BPMN processes 'Order' and 'Delivery' (workflow module 'orders') both have a "
                    + "multi-instance element with the id 'round', and 'Order' calls 'Delivery'"),
        warning);
    assertTrue(warning.contains("of 'Delivery' it gets the iteration of 'Delivery'. The one of 'Order' cannot"),
        warning);
    assertTrue(warning.contains("give the element in one of the two processes another id"), warning);

  }

  // --- the models ---

  private static WorkflowTaskWiring core() {

    final var core = TestCollaborators.aCoreClaimingEveryProcess();
    when(core.workflowsShareTheWorkflowAggregate(any(), any(), any())).thenReturn(true);
    when(core.workflowsShareTheWorkflowAggregate(any(), any(), eq(WITH_ITS_OWN_AGGREGATE))).thenReturn(false);
    return core;

  }

  /** Prepares the models the way the deployment does, and reads them. */
  private static List<HiddenIteration> hiddenIn(
      final BpmnModelInstance... models) {

    Arrays
        .stream(models)
        .forEach(model -> Camunda7CallActivities.prepareCallActivities(model, MODULE, core()));
    return Camunda7HiddenIterations.of(List.of(models));

  }

  private static BpmnModelInstance process(
      final String id,
      final String content) {

    return Bpmn
        .readModelFromStream(new ByteArrayInputStream("""
            <?xml version="1.0" encoding="UTF-8"?>
            <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" id="%1$sDefinitions" \
            targetNamespace="http://vanillabp.io/test">
              <bpmn:process id="%1$s" isExecutable="true"><bpmn:startEvent id="%1$sStart" />%2$s</bpmn:process>
            </bpmn:definitions>"""
            .formatted(id, content)
            .getBytes(StandardCharsets.UTF_8)));

  }

  private static String iteration(
      final String id,
      final String content) {

    return """
        <bpmn:subProcess id="%1$s"><bpmn:multiInstanceLoopCharacteristics>\
        <bpmn:loopCardinality>2</bpmn:loopCardinality></bpmn:multiInstanceLoopCharacteristics>\
        <bpmn:startEvent id="%1$sStart" />%2$s</bpmn:subProcess>"""
        .formatted(id, content);

  }

  private static String call(
      final String id,
      final String calledProcessId) {

    return """
        <bpmn:callActivity id="%s" calledElement="%s" />""".formatted(id, calledProcessId);

  }

}
