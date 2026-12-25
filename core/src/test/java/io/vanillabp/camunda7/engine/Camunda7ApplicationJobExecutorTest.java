package io.vanillabp.camunda7.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.impl.ProcessEngineImpl;
import org.camunda.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The class loader a job runs with, on a real engine: the one of the application during the job,
 * and the one the thread had before once the job is over.
 * <p>
 * The test runs the jobs on its own thread, the way a thread of the job executor runs them. So it
 * sees what the job leaves behind.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7ApplicationJobExecutorTest {

  private static final String PROCESS = "OneJob";

  private final ClassLoader ofTheApplication = new ClassLoader(getClass().getClassLoader()) {
  };

  private final ClassLoader ofTheThread = new ClassLoader(getClass().getClassLoader()) {
  };

  private final AtomicReference<ClassLoader> duringTheJob = new AtomicReference<>();

  private ClassLoader ofTheTest;

  private ProcessEngine processEngine;

  /** What the task of the model calls. */
  public final class Observer {

    /**
     * Notes the class loader of the thread, and fails where the test wants a failing job.
     *
     * @param failing Whether the job fails
     */
    public void observe(
        final boolean failing) {

      duringTheJob.set(Thread.currentThread().getContextClassLoader());
      if (failing) {
        throw new IllegalStateException("this job is meant to fail");
      }

    }

  }

  @BeforeEach
  public void rememberTheClassLoaderOfTheTest() {

    ofTheTest = Thread.currentThread().getContextClassLoader();

  }

  @AfterEach
  public void cleanUp() {

    Thread.currentThread().setContextClassLoader(ofTheTest);
    if (processEngine != null) {
      processEngine.close();
    }

  }

  /**
   * Builds an engine, starts one workflow and runs its job on the thread of the test.
   *
   * @param name The name of the engine and its database
   * @param classLoader The class loader the engine is configured with, or null
   * @param failing Whether the job fails
   */
  private void runOneJob(
      final String name,
      final ClassLoader classLoader,
      final boolean failing) {

    // the test hands the jobs over itself. So the executor only has to say that it is active,
    // which is what a running one says
    final var jobExecutor = new Camunda7ApplicationJobExecutor() {

      @Override
      public boolean isActive() {

        return true;

      }

    };
    final var configuration = new StandaloneInMemProcessEngineConfiguration();
    configuration.setProcessEngineName(name);
    configuration.setJdbcUrl("jdbc:h2:mem:%s".formatted(name));
    configuration.setHistoryTimeToLive("P1D");
    configuration.setJobExecutorActivate(false);
    configuration.setJobExecutor(jobExecutor);
    configuration.setClassLoader(classLoader);
    configuration.setBeans(Map.of("observer", new Observer()));
    processEngine = configuration.buildProcessEngine();
    processEngine
        .getRepositoryService()
        .createDeployment()
        .addModelInstance(
            "one-job.bpmn",
            Bpmn
                .createExecutableProcess(PROCESS)
                .startEvent()
                .serviceTask()
                .camundaAsyncBefore()
                .camundaExpression("${observer.observe(failing)}")
                .endEvent()
                .done())
        .deploy();
    processEngine
        .getRuntimeService()
        .startProcessInstanceByKey(PROCESS, Map.of("failing", failing));
    final var job = processEngine
        .getManagementService()
        .createJobQuery()
        .singleResult();

    Thread.currentThread().setContextClassLoader(ofTheThread);
    jobExecutor
        .getExecuteJobsRunnable(List.of(job.getId()), (ProcessEngineImpl) processEngine)
        .run();

  }

  @Test
  @DisplayName("A job runs with the class loader of the application, and the thread gets its own back")
  public void aJobRunsWithTheClassLoaderOfTheApplication() {

    runOneJob("class-loader-of-a-job", ofTheApplication, false);

    assertSame(ofTheApplication, duringTheJob.get());
    assertSame(ofTheThread, Thread.currentThread().getContextClassLoader());
    assertEquals(0, processEngine.getManagementService().createJobQuery().count(), "the job is done");

  }

  @Test
  @DisplayName("The thread gets its own class loader back after a job which failed, too")
  public void aFailedJobLeavesTheThreadAsItWas() {

    runOneJob("class-loader-of-a-failed-job", ofTheApplication, true);

    assertSame(ofTheApplication, duringTheJob.get());
    assertSame(ofTheThread, Thread.currentThread().getContextClassLoader());
    assertEquals(
        2,
        processEngine.getManagementService().createJobQuery().singleResult().getRetries(),
        "the job failed and has two of its three attempts left");

  }

  @Test
  @DisplayName("Without a class loader in the configuration the engine does what it always does")
  public void withoutAClassLoaderTheEngineTakesItsOwn() {

    runOneJob("class-loader-of-the-engine", null, false);

    assertSame(ProcessEngine.class.getClassLoader(), duringTheJob.get());
    assertSame(ofTheThread, Thread.currentThread().getContextClassLoader());

  }

}
