package io.vanillabp.camunda7;

import java.util.ArrayList;
import java.util.List;

import org.camunda.bpm.engine.impl.bpmn.parser.BpmnParseListener;
import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;

/**
 * Sets the parse listeners of an engine which a test builds itself.
 * <p>
 * The engine keeps the list it is given and adds its own listeners to it while it starts. With
 * an immutable list, for example from {@code List.of}, the start ends with an
 * {@code UnsupportedOperationException} which names no cause. So these methods always hand the
 * engine a list it can change.
 */
public final class ParseListeners {

  private ParseListeners() {
  }

  /**
   * Sets the listeners which run before the engine's own ones.
   *
   * @param configuration The engine to be built
   * @param listeners The listeners, in the order they run
   */
  public static void before(
      final ProcessEngineConfigurationImpl configuration,
      final BpmnParseListener... listeners) {

    configuration.setCustomPreBPMNParseListeners(new ArrayList<>(List.of(listeners)));

  }

  /**
   * Sets the listeners which run after the engine's own ones.
   *
   * @param configuration The engine to be built
   * @param listeners The listeners, in the order they run
   */
  public static void after(
      final ProcessEngineConfigurationImpl configuration,
      final BpmnParseListener... listeners) {

    configuration.setCustomPostBPMNParseListeners(new ArrayList<>(List.of(listeners)));

  }

}
