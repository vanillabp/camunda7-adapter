package io.vanillabp.camunda7.deployment;

import java.util.stream.Stream;

import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.BaseElement;
import org.camunda.bpm.model.bpmn.instance.BusinessRuleTask;
import org.camunda.bpm.model.bpmn.instance.EndEvent;
import org.camunda.bpm.model.bpmn.instance.FlowElement;
import org.camunda.bpm.model.bpmn.instance.IntermediateThrowEvent;
import org.camunda.bpm.model.bpmn.instance.MessageEventDefinition;
import org.camunda.bpm.model.bpmn.instance.SendTask;
import org.camunda.bpm.model.bpmn.instance.ServiceTask;
import org.camunda.bpm.model.bpmn.instance.Task;
import org.camunda.bpm.model.bpmn.instance.ThrowEvent;

/**
 * An element which Camunda 7 runs like a service task: a service, send or business rule task,
 * and an event which throws a message. A <code>&#64;WorkflowTask</code> method can serve each of
 * them.
 * <p>
 * A task names its implementation on itself. An event names it on its
 * <code>bpmn:messageEventDefinition</code>. That is the only difference, and this class hides it.
 * Everything else reads {@link #element()} for the id and {@link #implementation()} for the
 * attributes.
 *
 * @param element The task or the event, which is what a workflow stops at
 * @param implementation The element which has the <code>camunda:</code> attributes of the
 *          implementation
 * @param kind What a message calls the element, for example <code>message throw event</code>
 */
record Camunda7ServiceLikeElement(
                                  FlowElement element,
                                  BaseElement implementation,
                                  String kind) {

  /**
   * The elements of one process which the engine runs like a service task, the ones inside of
   * subprocesses included.
   *
   * @param model The BPMN model
   * @param bpmnProcessId The process id as the model knows it
   * @return The elements, tasks first
   */
  static Stream<Camunda7ServiceLikeElement> of(
      final BpmnModelInstance model,
      final String bpmnProcessId) {

    final var tasks = Stream
        .of(ServiceTask.class, SendTask.class, BusinessRuleTask.class)
        .flatMap(type -> model.getModelElementsByType(type).stream())
        .map(Task.class::cast)
        .map(task -> new Camunda7ServiceLikeElement(task, task, "task"));
    return Stream
        .of(
            tasks,
            eventsThrowingAMessage(model, IntermediateThrowEvent.class, "message throw event"),
            eventsThrowingAMessage(model, EndEvent.class, "message end event"))
        .flatMap(elements -> elements)
        .filter(serviceLike -> bpmnProcessId
            .equals(Camunda7DeploymentService.owningProcessId(serviceLike.element())));

  }

  private static <T extends ThrowEvent> Stream<Camunda7ServiceLikeElement> eventsThrowingAMessage(
      final BpmnModelInstance model,
      final Class<T> type,
      final String kind) {

    return model
        .getModelElementsByType(type)
        .stream()
        .flatMap(event -> event
            .getEventDefinitions()
            .stream()
            .filter(MessageEventDefinition.class::isInstance)
            .map(definition -> new Camunda7ServiceLikeElement(event, definition, kind)));

  }

  /**
   * Whether this is an event. An event may stand in a model without any implementation. Then the
   * workflow passes it and nothing is sent, so no method is missing. A task without an
   * implementation is a mistake.
   *
   * @return Whether the element is an event
   */
  boolean isEvent() {

    return element instanceof ThrowEvent;

  }

  /**
   * The kind as the first word of a sentence.
   *
   * @return The kind with a capital letter
   */
  String kindAtTheBeginning() {

    return Character.toUpperCase(kind.charAt(0)) + kind.substring(1);

  }

}
