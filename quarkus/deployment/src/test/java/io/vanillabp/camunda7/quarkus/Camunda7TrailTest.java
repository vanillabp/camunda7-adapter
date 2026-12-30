package io.vanillabp.camunda7.quarkus;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.camunda7.quarkus.workflowended.EndedAggregate;
import io.vanillabp.camunda7.quarkus.workflowended.EndedPersistence;
import io.vanillabp.camunda7.quarkus.workflowended.EndedWorkflowService;
import io.vanillabp.integration.test.utils.Await;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import jakarta.inject.Inject;
import jakarta.transaction.UserTransaction;

/**
 * With DEBUG on, a reader follows every step between VanillaBP and the engine, in both
 * directions, on Quarkus. And nothing after the start is louder than DEBUG.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7TrailTest {

  private static final String PERSONAL_DATA = "Jane Doe";

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(EndedAggregate.class)
          .addClass(EndedPersistence.class)
          .addClass(EndedWorkflowService.class)
          .addAsResource("application.yaml")
          .addAsResource("c7-ended/processes/ended-process.bpmn", "c7-test/processes/ended-process.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"))
      .overrideRuntimeConfigKey("quarkus.datasource.jdbc.url", "jdbc:h2:mem:c7-trail-test;DB_CLOSE_DELAY=-1")
      .overrideRuntimeConfigKey("quarkus.log.category.\"io.vanillabp\".level", "DEBUG");

  @Inject
  EndedWorkflowService workflowService;

  @Inject
  UserTransaction userTransaction;

  /**
   * Keeps what VanillaBP logged. The lines come from the outbox and from the job executor.
   */
  private static class WhatWasLogged extends Handler {

    private final List<LogRecord> records = new CopyOnWriteArrayList<>();

    @Override
    public void publish(
        final LogRecord record) {

      records.add(record);

    }

    @Override
    public void flush() {
      // nothing is buffered
    }

    @Override
    public void close() {
      // nothing is open
    }

  }

  private final WhatWasLogged logged = new WhatWasLogged();

  private final Logger vanillaBp = Logger.getLogger("io.vanillabp");

  @BeforeEach
  public void readTheLog() {

    logged.setLevel(Level.ALL);
    vanillaBp.addHandler(logged);

  }

  @AfterEach
  public void leaveTheLogAsItWas() {

    vanillaBp.removeHandler(logged);

  }

  private List<String> trail() {

    return logged.records
        .stream()
        .filter(record -> record.getLoggerName().equals("io.vanillabp.trail"))
        .map(LogRecord::getMessage)
        .toList();

  }

  /**
   * The lines an action wrote, without the ones of a delivery which ran inside of it.
   */
  private List<String> linesOf(
      final String action) {

    return trail()
        .stream()
        .filter(line -> line.contains("[action=%s,".formatted(action)))
        .toList();

  }

  private static String stepOf(
      final String line) {

    return line.substring(0, line.indexOf(':'));

  }

  /**
   * The steps between the adapter and the engine. The others are the ones of the core.
   */
  private List<String> stepsAtTheEngine(
      final String action) {

    return linesOf(action)
        .stream()
        .map(Camunda7TrailTest::stepOf)
        .filter(step -> step.contains("BPMS") && !step.equals("BPMS_ELECTED"))
        .toList();

  }

  private String lineOf(
      final String action,
      final Predicate<String> line) {

    return linesOf(action)
        .stream()
        .filter(line)
        .findFirst()
        .orElseThrow(() -> new AssertionError(trail().toString()));

  }

  @Test
  @DisplayName("A workflow is followed to the engine, through its task and to its end")
  public void aWorkflowThereAndBack() throws Exception {

    userTransaction.begin();
    final var aggregateId = workflowService.startWorkflow(PERSONAL_DATA).getId();
    userTransaction.commit();
    Await
        .until(
            () -> linesOf("WORKFLOW_ENDED")
                .stream()
                .anyMatch(line -> line.startsWith("HANDED_BACK_TO_BPMS")),
            Duration.ofSeconds(30),
            "the end of the workflow to be handed back");

    // is it a repeated start? And then the start
    Assertions
        .assertEquals(
            List.of("CALLING_BPMS", "BPMS_ANSWERED", "CALLING_BPMS", "BPMS_ANSWERED"),
            stepsAtTheEngine("START_WORKFLOW"),
            () -> trail().toString());
    final var started = lineOf("START_WORKFLOW", line -> line.startsWith("BPMS_ANSWERED: workflow '"));
    Assertions.assertTrue(started.matches("BPMS_ANSWERED: workflow '(.+)' runs .*workflow\\.id=\\1[],].*"), started);

    // the engine tells about the new workflow while the start still runs, and the context of
    // the start is back afterwards
    final var trail = trail();
    final var told = trail.indexOf(lineOf("WORKFLOW_STARTED_BY_BPMS", line -> line.startsWith("RECEIVED_FROM_BPMS")));
    Assertions
        .assertTrue(
            trail
                .indexOf(
                    lineOf("START_WORKFLOW", line -> line.startsWith("CALLING_BPMS: start a workflow"))) < told,
            trail.toString());
    Assertions.assertTrue(told < trail.indexOf(started), trail.toString());

    // the task, with what it changed for the engine
    Assertions
        .assertEquals(
            List.of("RECEIVED_FROM_BPMS", "CALLING_BPMS", "BPMS_ANSWERED", "HANDED_BACK_TO_BPMS"),
            stepsAtTheEngine("TASK_DELIVERY"),
            () -> trail().toString());
    final var complete = lineOf("TASK_DELIVERY", line -> line.startsWith("HANDED_BACK_TO_BPMS"));
    Assertions.assertTrue(complete.startsWith("HANDED_BACK_TO_BPMS: the task is complete"), complete);

    Assertions
        .assertEquals(List.of("RECEIVED_FROM_BPMS", "HANDED_BACK_TO_BPMS"), stepsAtTheEngine("WORKFLOW_ENDED"));
    final var end = lineOf("WORKFLOW_ENDED", line -> line.startsWith("RECEIVED_FROM_BPMS"));
    Assertions
        .assertTrue(end.startsWith("RECEIVED_FROM_BPMS: the end of the workflow at 'EndEvent_1'"), end);
    Assertions.assertTrue(end.contains("workflow.id="), end);
    Assertions.assertTrue(end.contains("workflow.aggregate.id=%d,".formatted(aggregateId)), end);

    trail.forEach(line -> Assertions.assertFalse(line.contains(PERSONAL_DATA), line));
    Assertions
        .assertEquals(
            List.of(),
            logged.records
                .stream()
                .filter(record -> record.getLevel().intValue() >= Level.INFO.intValue())
                .map(LogRecord::getMessage)
                .toList());

  }

}
