package io.vanillabp.camunda7.deployment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;

import org.camunda.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.camunda7.TestCollaborators;
import io.vanillabp.camunda7.wiring.Camunda7AllowListenersResolver;
import io.vanillabp.camunda7.wiring.Camunda7TaskExpressionManager;
import io.vanillabp.camunda7.wiring.Camunda7TaskRegistry;
import io.vanillabp.integration.adapter.spi.workflowtask.TaskInvocationContext;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskInvoker;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskOutcome;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A user task whose form key is also the name in an expression, evaluated by a real engine. The
 * form key is no expression. So it must not take the name away from the listener on that user task,
 * or from a service task of the same name.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7ListenerNamedLikeAFormKeyTest {

  private static final String MODULE = "loan-approval";

  private static final String PROCESS = "LoanApproval";

  private static final String A_SERVICE_TASK = """
      <bpmn:serviceTask id="Activity_Service" camunda:expression="${approve}" />
      <bpmn:sequenceFlow id="toService" sourceRef="Start" targetRef="Activity_Service" />
      <bpmn:sequenceFlow id="toUser" sourceRef="Activity_Service" targetRef="Activity_User" />
      """;

  private static final String NO_SERVICE_TASK = """
      <bpmn:sequenceFlow id="toUser" sourceRef="Start" targetRef="Activity_User" />
      """;

  @Test
  @DisplayName("The listener runs where a service task has the same name, and so does the service task")
  public void theListenerRunsNextToAServiceTaskOfTheSameName() {

    assertEquals(List.of("Activity_Service", "Activity_User"), elementsServedBy(A_SERVICE_TASK));

  }

  @Test
  @DisplayName("The listener runs where only the form key has the same name")
  public void theListenerRunsNextToTheFormKeyAlone() {

    assertEquals(List.of("Activity_User"), elementsServedBy(NO_SERVICE_TASK));

  }

  /**
   * Runs a workflow up to the user task.
   *
   * @param beforeTheUserTask What the model has between the start and the user task
   * @return The elements a method was called for, in order
   */
  private static List<String> elementsServedBy(
      final String beforeTheUserTask) {

    final var served = new ArrayList<String>();
    final var invoker = mock(WorkflowTaskInvoker.class);
    when(invoker.workflowTaskHandlerExists(anyString(), anyString(), anyString())).thenReturn(true);
    when(invoker.invokeWorkflowTask(any(), any(), any())).thenAnswer(invocation -> {
      served.add(invocation.<TaskInvocationContext>getArgument(2).getBpmnElementId());
      return WorkflowTaskOutcome.completed();
    });

    final var registry = new Camunda7TaskRegistry();
    final var configuration = new StandaloneInMemProcessEngineConfiguration();
    configuration.setJdbcUrl("jdbc:h2:mem:listener-named-like-a-form-key");
    configuration.setProcessEngineName("listener-named-like-a-form-key");
    configuration.setJobExecutorActivate(false);
    configuration.setHistoryTimeToLive("P30D");
    configuration.setExpressionManager(new Camunda7TaskExpressionManager(registry, invoker));
    final var engine = configuration.buildProcessEngine();
    try {
      // the service hands the registry its reading of a model, so the tasks are looked up in the
      // order of a real start
      final var service = new Camunda7DeploymentService(
          "c7", engine.getRepositoryService(), mock(Camunda7WorkflowProcessingLifecycle.class), TestCollaborators
              .builder()
              .workflowTaskInvoker(invoker)
              .build(), registry);
      service
          .setAllowListenersResolver((
              workflowModuleId,
              bpmnProcessId) -> new Camunda7AllowListenersResolver.Setting(
                  true, "vanillabp.adapters.c7.allow-listeners"));
      registry.registerProcess(MODULE, PROCESS, PROCESS);
      engine
          .getRepositoryService()
          .createDeployment()
          .addString("model.bpmn",
              """
                  <?xml version="1.0" encoding="UTF-8"?>
                  <bpmn:definitions xmlns:bpmn="http://www.omg.org/spec/BPMN/20100524/MODEL" xmlns:camunda="http://camunda.org/schema/1.0/bpmn" id="defs" targetNamespace="http://bpmn.io/schema/bpmn">
                    <bpmn:process id="%s" isExecutable="true">
                      <bpmn:startEvent id="Start" />
                      %s
                      <bpmn:userTask id="Activity_User" camunda:formKey="approve">
                        <bpmn:extensionElements>
                          <camunda:executionListener event="start" expression="${approve}" />
                        </bpmn:extensionElements>
                      </bpmn:userTask>
                    </bpmn:process>
                  </bpmn:definitions>
                  """
                  .formatted(PROCESS, beforeTheUserTask))
          .deploy();
      engine.getRuntimeService().startProcessInstanceByKey(PROCESS, "4711");
    } finally {
      engine.close();
    }
    return served;

  }

}
