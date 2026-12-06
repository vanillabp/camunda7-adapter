package io.vanillabp.camunda7.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.cfg.StandaloneProcessEngineConfiguration;
import org.camunda.bpm.engine.impl.jobexecutor.JobExecutor;
import org.camunda.bpm.engine.variable.Variables;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.camunda.bpm.model.bpmn.BpmnModelInstance;
import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * <code>job-executor.acquire-by-priority</code> together with
 * <code>sleep-until-something-is-due</code>, on a real engine whose job executor sleeps.
 * <p>
 * The engine fetches only jobs which are due. With both keys on, it orders them by priority
 * first and by due date second. So a job with a high priority runs first among the jobs which
 * are due, and a job which is not due yet waits for its due date, whatever its priority. See
 * decision 71 in the repository's DECISIONS.md.
 * <p>
 * The job executor here has one thread, a queue of one and fetches one job per cycle. Then more
 * jobs are due than one cycle fetches, and the first job to run is the one the first cycle
 * picked. Every job gets a due date when it is written ({@code ensureJobDueDateNotNull}), so
 * without a priority the order by due date picks the oldest job. The jobs with a low priority are
 * written first, so a test which does not see the high one first knows that the priority made
 * the difference.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7AcquireByPriorityWhileSleepingTest {

  private static final String WORKER = "APrioritizedWorker";

  private static final String SLEEPER = "APrioritizedSleeper";

  private static final String HIGH = "high";

  private static final int LOW_JOBS = 5;

  /**
   * How long a test waits for the jobs to run, before it says that they never will. Nothing is
   * measured against it, so it is used up only when a test fails.
   */
  private static final long PATIENCE = 30000;

  private ProcessEngine processEngine;

  private JobExecutor jobExecutor;

  /** The names of the jobs which ran, in the order they ran. */
  private final List<String> ranInThisOrder = new CopyOnWriteArrayList<>();

  /** When each job ran, in the same order. */
  private final List<Long> ranAt = new CopyOnWriteArrayList<>();

  private CountDownLatch everyJobRan;

  /** What the models call when one of their jobs runs. */
  public final class Recorder {

    /**
     * Notes that a job ran.
     *
     * @param name The name the workflow was started with
     */
    public void record(
        final String name) {

      ranInThisOrder.add(name);
      ranAt.add(System.currentTimeMillis());
      everyJobRan.countDown();

    }

  }

  @AfterEach
  public void closeTheEngine() {

    if (jobExecutor != null) {
      jobExecutor.shutdown();
    }
    if (processEngine != null) {
      processEngine.close();
    }

  }

  private static BpmnModelInstance aWorkflowWithAJobWhichIsDueNow() {

    return Bpmn
        .createExecutableProcess(WORKER)
        .startEvent()
        .serviceTask()
        .camundaAsyncBefore()
        .camundaJobPriority("${priority}")
        .camundaExpression("${recorder.record(name)}")
        .endEvent()
        .done();

  }

  private static BpmnModelInstance aWorkflowWithATimerOfAHighPriority() {

    return Bpmn
        .createExecutableProcess(SLEEPER)
        .startEvent()
        .intermediateCatchEvent()
        .camundaJobPriority("100")
        .timerWithDuration("${duration}")
        .serviceTask()
        .camundaExpression("${recorder.record(name)}")
        .endEvent()
        .done();

  }

  /**
   * Builds an engine whose job executor sleeps until something is due, with the adapter's own
   * code for both keys, and deploys both models. The job executor does not run yet.
   */
  private void aSleepingEngine(
      final String name,
      final boolean acquireByPriority,
      final int expectedJobs) {

    everyJobRan = new CountDownLatch(expectedJobs);
    final var h2 = new JdbcDataSource();
    h2.setURL("jdbc:h2:mem:%s;DB_CLOSE_DELAY=-1".formatted(name));

    final var properties = new Camunda7EngineProperties();
    properties.setSleepUntilSomethingIsDue(true);
    final var settings = properties.getJobExecutor();
    settings.setCorePoolSize(1);
    settings.setMaxPoolSize(1);
    settings.setQueueCapacity(1);
    settings.setMaxJobsPerAcquisition(1);
    settings.setAcquireByPriority(acquireByPriority);
    Camunda7JobExecutorSettings.validate(name, settings);

    final var executor = new Camunda7SleepingJobExecutor(name);
    Camunda7JobExecutorSettings.applyThreadPoolTo(executor, settings);

    final var configuration = new StandaloneProcessEngineConfiguration();
    configuration.setProcessEngineName(name);
    configuration.setBeans(Map.of("recorder", new Recorder()));
    configuration.setDataSource(h2);
    configuration.setDatabaseSchemaUpdate("create-drop");
    configuration.setHistoryTimeToLive("P180D");
    configuration.setEnsureJobDueDateNotNull(true);
    configuration.setJobExecutorActivate(false);
    configuration.setJobExecutor(executor);
    Camunda7JobExecutorSleep.applyTo(name, configuration, properties);
    Camunda7JobExecutorSettings.applyTo(configuration, executor, settings);

    processEngine = configuration.buildProcessEngine();
    jobExecutor = ((ProcessEngineConfigurationImpl) processEngine.getProcessEngineConfiguration())
        .getJobExecutor();

    processEngine
        .getRepositoryService()
        .createDeployment()
        .addModelInstance("worker.bpmn", aWorkflowWithAJobWhichIsDueNow())
        .addModelInstance("sleeper.bpmn", aWorkflowWithATimerOfAHighPriority())
        .deploy();

  }

  private void startAWorker(
      final String name,
      final int priority) throws InterruptedException {

    processEngine
        .getRuntimeService()
        .startProcessInstanceByKey(WORKER, Variables
            .putValue("name", name)
            .putValue("priority", priority));
    // a due date has milliseconds. So the next job is due a little later, and the order by
    // due date is the order of writing
    Thread.sleep(10);

  }

  private void theLowJobsAndThenTheHighOne() throws InterruptedException {

    for (int i = 1; i <= LOW_JOBS; ++i) {
      startAWorker("low-"
          + i, 0);
    }
    startAWorker(HIGH, 100);

  }

  private void waitForEveryJob() throws InterruptedException {

    assertTrue(
        everyJobRan.await(PATIENCE, TimeUnit.MILLISECONDS),
        () -> "only these jobs ran within %d ms: %s".formatted(PATIENCE, ranInThisOrder));

  }

  @Test
  @DisplayName("with the sleep on, the job of the highest priority runs first among the jobs which are due")
  public void theHighPriorityRunsFirstWhileTheEngineSleeps() throws InterruptedException {

    aSleepingEngine("c7-priority-while-sleeping", true, LOW_JOBS + 1);
    theLowJobsAndThenTheHighOne();

    jobExecutor.start();
    waitForEveryJob();

    assertEquals(HIGH, ranInThisOrder.get(0), ranInThisOrder::toString);

  }

  @Test
  @DisplayName("without the priority, the sleep fetches the job which is due first")
  public void withoutThePriorityTheDueDateDecides() throws InterruptedException {

    aSleepingEngine("c7-due-date-while-sleeping", false, LOW_JOBS + 1);
    theLowJobsAndThenTheHighOne();

    jobExecutor.start();
    waitForEveryJob();

    assertEquals("low-1", ranInThisOrder.get(0), ranInThisOrder::toString);

  }

  @Test
  @DisplayName("a job of a high priority which is not due yet waits for its due date")
  public void aHighPriorityWhichIsNotDueWaitsForItsDueDate() throws InterruptedException {

    final var timer = Duration.ofSeconds(2);
    aSleepingEngine("c7-priority-not-due", true, LOW_JOBS + 1);
    // read before the timer is written, so its due date is at least this plus the timer
    final var timerWritten = System.currentTimeMillis();
    processEngine
        .getRuntimeService()
        .startProcessInstanceByKey(SLEEPER, Variables
            .putValue("name", HIGH)
            .putValue("duration", timer.toString()));
    for (int i = 1; i <= LOW_JOBS; ++i) {
      startAWorker("low-"
          + i, 0);
    }

    jobExecutor.start();
    waitForEveryJob();

    assertEquals(HIGH, ranInThisOrder.get(LOW_JOBS), ranInThisOrder::toString);
    assertTrue(
        ranAt.get(LOW_JOBS) >= timerWritten + timer.toMillis(),
        () -> "the timer ran %d ms after it was written, which is before it was due"
            .formatted(ranAt.get(LOW_JOBS) - timerWritten));

  }

}
