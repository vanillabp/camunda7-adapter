package io.vanillabp.camunda7.engine;

import java.util.List;

import org.camunda.bpm.engine.impl.ProcessEngineImpl;
import org.camunda.bpm.engine.impl.jobexecutor.DefaultJobExecutor;
import org.camunda.bpm.engine.impl.jobexecutor.ExecuteJobsRunnable;
import org.camunda.bpm.engine.impl.util.ClassLoaderUtil;

/**
 * The engine's own job executor, which runs each job with the class loader of the application.
 * <p>
 * The engine switches the thread of a job to the class loader of the engine classes. In a
 * Quarkus test and in dev mode that is not the class loader of the application. Quarkus finds the
 * configuration by the class loader of the current thread. So a task which was the first to use a
 * service with configuration failed with "No configuration is available for this class loader".
 * <p>
 * The class loader comes from the engine's configuration, where the Quarkus module puts the one
 * of the application. The application's class loader also finds the engine classes, so the engine
 * loses nothing. An engine without a class loader of its own keeps what the engine does.
 */
public class Camunda7ApplicationJobExecutor extends DefaultJobExecutor {

  /**
   * Builds the executor. The adapter sizes its thread pool afterwards.
   */
  public Camunda7ApplicationJobExecutor() {
  }

  @Override
  public Runnable getExecuteJobsRunnable(
      final List<String> jobIds,
      final ProcessEngineImpl processEngine) {

    final var ofTheApplication = processEngine
        .getProcessEngineConfiguration()
        .getClassLoader();
    if (ofTheApplication == null) {
      return super.getExecuteJobsRunnable(jobIds, processEngine);
    }
    return new ExecuteJobsRunnable(jobIds, processEngine) {

      @Override
      protected ClassLoader switchClassLoader() {

        final var before = ClassLoaderUtil.getContextClassloader();
        ClassLoaderUtil.setContextClassloader(ofTheApplication);
        return before;

      }

    };

  }

}
