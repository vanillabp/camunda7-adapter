package io.vanillabp.camunda7.it;

import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;

/**
 * Serves both versions of <code>BeanExpressionProcess</code>. Its only method names the element
 * and not the expression.
 */
@Service
@Profile("bean-expression")
@WorkflowService(
    workflowAggregateClass = BeanExpressionAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "BeanExpressionProcess"))
public class BeanExpressionWorkflowService {

  private final AtomicInteger calls = new AtomicInteger();

  private final ProcessService<BeanExpressionAggregate> processService;

  private final BeanExpressionRepository repository;

  public BeanExpressionWorkflowService(
      final ProcessService<BeanExpressionAggregate> processService,
      final BeanExpressionRepository repository) {

    this.processService = processService;
    this.repository = repository;

  }

  public BeanExpressionAggregate startWorkflow() {

    return processService.startWorkflow(new BeanExpressionAggregate());

  }

  public void continueWorkflow(
      final Long id) {

    processService.correlateMessage(repository.findById(id).orElseThrow(), "BeanExpressionContinue");

  }

  @WorkflowTask(id = "BE_Input")
  public void serve(
      final BeanExpressionAggregate aggregate) {

    calls.incrementAndGet();
    aggregate.setServed(true);

  }

  /** How often the method was entered, whatever became of the transaction. */
  public int calls() {

    return calls.get();

  }

}
