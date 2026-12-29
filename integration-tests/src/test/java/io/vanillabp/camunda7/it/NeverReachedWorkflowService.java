package io.vanillabp.camunda7.it;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.MultiInstanceElement;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * Three methods which name the same multi-instance element. The first one serves a task inside of
 * it. The second one serves a task of the called process, which the element calls. The third one
 * serves a task on another branch, so its parameter is always <code>null</code>.
 */
@Service
@Profile("never-reached")
@WorkflowService(
    workflowAggregateClass = NeverReachedAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "NeverReachedCaller"),
    secondaryBpmnProcesses = @BpmnProcess(bpmnProcessId = "NeverReachedChild"))
public class NeverReachedWorkflowService {

  @WorkflowTask
  public void insideTheElement(
      final NeverReachedAggregate aggregate,
      @MultiInstanceElement("NR_Orders") final String order) {
    // only the start of the application is tested
  }

  @WorkflowTask
  public void inTheCalledProcess(
      final NeverReachedAggregate aggregate,
      @MultiInstanceElement("NR_Orders") final String order) {
    // only the start of the application is tested
  }

  @WorkflowTask
  public void onAnotherBranch(
      final NeverReachedAggregate aggregate,
      @MultiInstanceElement("NR_Orders") final String order) {
    // only the start of the application is tested
  }

}
