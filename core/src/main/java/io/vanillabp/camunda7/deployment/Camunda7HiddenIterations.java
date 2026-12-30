package io.vanillabp.camunda7.deployment;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.camunda.bpm.model.bpmn.instance.Activity;
import org.camunda.bpm.model.bpmn.instance.CallActivity;
import org.camunda.bpm.model.bpmn.instance.MultiInstanceLoopCharacteristics;
import org.camunda.bpm.model.bpmn.instance.Process;
import org.camunda.bpm.model.xml.instance.ModelElementInstance;

import io.vanillabp.camunda7.wiring.Camunda7CallActivities;

/**
 * Finds the iterations of a calling process which a task of the called process cannot ask for,
 * because both processes use one element id for a multi-instance element.
 * <p>
 * A method names an iteration by the id of its element, and by nothing else. An id is unique in
 * one process, but not over a call activity. Where both iterations are around a task, the method
 * gets the one closest to the task, see {@code Camunda7MultiInstances}. The other one is hidden.
 * <p>
 * Only the models of one workflow module are read, because an iteration never crosses into
 * another module. A call activity which names its process in an expression is not followed.
 * Nobody knows at this point which process it calls. The same holds for a process which calls
 * itself. It has the same id twice by design, and no other id would help.
 */
final class Camunda7HiddenIterations {

  private Camunda7HiddenIterations() {
  }

  /**
   * One pair of processes with the ids both of them use.
   *
   * @param callingProcessId The process whose iteration is hidden, as the engine knows it
   * @param calledProcessId The process it calls, directly or through others, as the engine
   *          knows it
   * @param elementIds The multi-instance elements both processes have, in the order of the
   *          called model
   */
  record HiddenIteration(
                         String callingProcessId,
                         String calledProcessId,
                         Set<String> elementIds) {
  }

  private record Pair(
                      String callingProcessId,
                      String calledProcessId) {
  }

  /**
   * Reads the models of a workflow module as they are deployed. The call activities have the
   * note about the workflow aggregate by then, and an iteration crosses only those which have
   * it.
   *
   * @param models The models of the workflow module, one per file
   * @return One entry per pair of processes, possibly empty
   */
  static List<HiddenIteration> of(
      final Collection<BpmnModelInstance> models) {

    final var processes = new LinkedHashMap<String, Process>();
    models
        .forEach(model -> model
            .getModelElementsByType(Process.class)
            .forEach(process -> processes.put(process.getId(), process)));
    final var hidden = new LinkedHashMap<Pair, Set<String>>();
    processes
        .keySet()
        .forEach(processId -> follow(processId, Map.of(), Set.of(processId), processes, hidden));
    return hidden
        .entrySet()
        .stream()
        .map(entry -> new HiddenIteration(
            entry.getKey().callingProcessId(), entry.getKey().calledProcessId(), entry.getValue()))
        .toList();

  }

  /**
   * Follows the call activities of one process.
   *
   * @param processId The process
   * @param iterationsAround The iterations its callers brought along, with the process each of
   *          them belongs to
   * @param path The processes on the way here, this one included
   * @param processes Every process of the workflow module
   * @param hidden Collects what was found
   */
  private static void follow(
      final String processId,
      final Map<String, String> iterationsAround,
      final Set<String> path,
      final Map<String, Process> processes,
      final Map<Pair, Set<String>> hidden) {

    elementsOf(processes.get(processId), CallActivity.class)
        .filter(Camunda7CallActivities::continuesTheCallersWorkflowAggregate)
        .forEach(callActivity -> {
          final var calledProcessId = callActivity.getCalledElement();
          if (path.contains(calledProcessId) || !processes.containsKey(calledProcessId)) {
            return;
          }
          final var aroundTheCalledProcess = new LinkedHashMap<>(iterationsAround);
          Camunda7MultiInstanceItems
              .elementsAround(callActivity)
              .forEach(elementId -> aroundTheCalledProcess.put(elementId, processId));
          elementsOf(processes.get(calledProcessId), Activity.class)
              .filter(activity -> activity.getLoopCharacteristics() instanceof MultiInstanceLoopCharacteristics)
              .map(Activity::getId)
              .filter(aroundTheCalledProcess::containsKey)
              .forEach(elementId -> hidden
                  .computeIfAbsent(
                      new Pair(aroundTheCalledProcess.get(elementId), calledProcessId),
                      pair -> new LinkedHashSet<>())
                  .add(elementId));
          final var pathOfTheCalledProcess = new LinkedHashSet<>(path);
          pathOfTheCalledProcess.add(calledProcessId);
          follow(calledProcessId, aroundTheCalledProcess, pathOfTheCalledProcess, processes, hidden);
        });

  }

  private static <T extends ModelElementInstance> java.util.stream.Stream<T> elementsOf(
      final Process process,
      final Class<T> type) {

    return process
        .getModelInstance()
        .getModelElementsByType(type)
        .stream()
        .filter(element -> isIn(process, element));

  }

  private static boolean isIn(
      final Process process,
      final ModelElementInstance element) {

    var around = element.getParentElement();
    while (around != null) {
      if (around.equals(process)) {
        return true;
      }
      around = around.getParentElement();
    }
    return false;

  }

}
