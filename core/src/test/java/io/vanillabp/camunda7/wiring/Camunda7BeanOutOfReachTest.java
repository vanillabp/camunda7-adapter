package io.vanillabp.camunda7.wiring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.util.Map;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.ProcessEngineException;
import org.camunda.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.camunda.bpm.engine.impl.el.JuelExpressionManager;
import org.camunda.bpm.impl.juel.jakarta.el.CompositeELResolver;
import org.camunda.bpm.impl.juel.jakarta.el.ELResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskInvoker;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * What the resolver of this adapter says about a bean which the engine does not resolve, while a
 * decision is evaluated. Nothing knows an execution there. A workflow which reaches such a bean is
 * in {@code Camunda7BeansInExpressionsIT}.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7BeanOutOfReachTest {

  private ProcessEngine engine;

  @BeforeEach
  public void bootTheEngine() {

    final var taskRegistry = new Camunda7TaskRegistry();
    taskRegistry.setAdapterId("c7");
    final var configuration = new StandaloneInMemProcessEngineConfiguration();
    configuration.setJdbcUrl("jdbc:h2:mem:bean-out-of-reach-%s;DB_CLOSE_DELAY=-1".formatted(System.nanoTime()));
    configuration.setJobExecutorActivate(false);
    configuration.setHistoryTimeToLive("P30D");
    configuration.setExpressionManager(new JuelExpressionManager() {

      @Override
      protected ELResolver createElResolver() {

        final var resolvers = (CompositeELResolver) super.createElResolver();
        resolvers
            .add(new Camunda7TaskELResolver(
                taskRegistry, mock(WorkflowTaskInvoker.class), "office"::equals));
        return resolvers;

      }

    });
    engine = configuration.buildProcessEngine();

  }

  @AfterEach
  public void closeTheEngine() {

    engine.close();

  }

  private Object evaluate(
      final String expression,
      final Map<String, Object> variables) {

    engine
        .getRepositoryService()
        .createDeployment()
        .addString("rating.dmn",
            """
                <?xml version="1.0" encoding="UTF-8"?>
                <definitions xmlns="https://www.omg.org/spec/DMN/20191111/MODEL/" xmlns:camunda="http://camunda.org/schema/1.0/dmn" id="defs" name="d" namespace="http://vanillabp.io/test">
                  <decision id="rating" name="Rating">
                    <decisionTable id="table">
                      <input id="input"><inputExpression id="read" typeRef="string" expressionLanguage="juel"><text>%s</text></inputExpression></input>
                      <output id="output" name="result" typeRef="string" />
                      <rule id="rule">
                        <inputEntry id="entry"><text>"A"</text></inputEntry>
                        <outputEntry id="written"><text>"found"</text></outputEntry>
                      </rule>
                    </decisionTable>
                  </decision>
                </definitions>
                """
                .formatted(expression))
        .deploy();
    final var result = engine
        .getDecisionService()
        .evaluateDecisionTableByKey("rating", variables)
        .getSingleResult();
    return result == null
        ? null
        : result.getSingleEntry();

  }

  private static String everyMessageOf(
      final Throwable failure) {

    final var messages = new StringBuilder();
    for (var cause = failure; cause != null; cause = cause.getCause()) {
      messages.append(cause.getMessage()).append('\n');
    }
    return messages.toString();

  }

  @Test
  @DisplayName("A decision which names a bean fails and names the key")
  public void aDecisionWhichNamesABeanNamesTheKey() {

    final var failure = assertThrows(RuntimeException.class, () -> evaluate("office.rating()", Map.of()));

    final var message = everyMessageOf(failure);
    assertTrue(message.contains("'office' is the name of a Spring bean"), message);
    assertTrue(message.contains("'vanillabp.adapters.c7.beans-in-expressions: true'"), message);

  }

  @Test
  @DisplayName("A variable of the same name still answers")
  public void aVariableOfTheSameNameAnswers() {

    assertEquals("found", evaluate("office", Map.of("office", "A")));
    assertNull(evaluate("office", Map.of("office", "B")));

  }

  @Test
  @DisplayName("A name nobody knows is an unknown name, and the resolver does not ask itself for the execution without an end")
  public void anUnknownNameStaysUnknown() {

    final var failure = assertThrows(ProcessEngineException.class, () -> evaluate("nobody", Map.of()));

    assertTrue(everyMessageOf(failure).contains("nobody"), () -> everyMessageOf(failure));

  }

}
