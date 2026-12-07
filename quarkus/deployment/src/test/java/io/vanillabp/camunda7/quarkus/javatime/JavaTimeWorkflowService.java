package io.vanillabp.camunda7.quarkus.javatime;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.concurrent.atomic.AtomicReference;

import io.vanillabp.spi.process.ProcessService;
import io.vanillabp.spi.service.BpmnProcess;
import io.vanillabp.spi.service.TaskParam;
import io.vanillabp.spi.service.WorkflowService;
import io.vanillabp.spi.service.WorkflowTask;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * Owns <code>JavaTimeInSpin</code>. Its one handler receives the three nested points in
 * time after the engine wrote them with SPIN and read them back. It keeps what arrived for
 * the test.
 */
@ApplicationScoped
@WorkflowService(
    workflowAggregateClass = JavaTimeAggregate.class,
    bpmnProcess = @BpmnProcess(bpmnProcessId = "JavaTimeInSpin"))
public class JavaTimeWorkflowService {

  /**
   * What the handler received last, or <code>null</code> before it ran.
   */
  public static final AtomicReference<JavaTimeSchedule> ARRIVED = new AtomicReference<>();

  @Inject
  ProcessService<JavaTimeAggregate> processService;

  public JavaTimeAggregate startWorkflow() {

    final var aggregate = new JavaTimeAggregate();
    aggregate.fillWithTheSample();
    return processService.startWorkflow(aggregate);

  }

  @WorkflowTask
  public void scheduleArrives(
      final JavaTimeAggregate aggregate,
      @TaskParam("dueDate") final LocalDate dueDate,
      @TaskParam("receivedAt") final Instant receivedAt,
      @TaskParam("promisedAt") final OffsetDateTime promisedAt) {

    ARRIVED.set(new JavaTimeSchedule(dueDate, receivedAt, promisedAt));

  }

}
