package io.vanillabp.camunda7.quarkus;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.camunda7.engine.Camunda7SleepingJobExecutor;
import io.vanillabp.camunda7.quarkus.runtime.Camunda7QuarkusEngineRegistry;
import io.vanillabp.camunda7.quarkus.sample.TestAggregate;
import io.vanillabp.camunda7.quarkus.sample.TestAggregatePersistence;
import io.vanillabp.camunda7.quarkus.sample.TestWorkflowService;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import jakarta.inject.Inject;

/**
 * The keys below <code>vanillabp.adapters.&lt;id&gt;.job-executor</code> on Quarkus. Each value
 * reaches the engine's own job executor, its thread pool or the engine configuration, also on an
 * engine which sleeps until something is due. The checks themselves are
 * {@code Camunda7JobExecutorSettingsTest} in the core.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7JobExecutorKeysTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(TestAggregate.class)
          .addClass(TestAggregatePersistence.class)
          .addClass(TestWorkflowService.class)
          .addAsResource("job-executor-keys/application.yaml", "application.yaml")
          .addAsResource("c7-test/processes/test-process.bpmn", "c7-test/processes/test-process.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"));

  @Inject
  Camunda7QuarkusEngineRegistry engineRegistry;

  @Test
  public void eachKeyReachesTheEngine() {

    final var configuration = (ProcessEngineConfigurationImpl) engineRegistry
        .engineFor("c7")
        .getProcessEngine()
        .getProcessEngineConfiguration();
    final var jobExecutor = Assertions.assertInstanceOf(Camunda7SleepingJobExecutor.class, configuration
        .getJobExecutor());
    Assertions.assertEquals(4, jobExecutor.getCorePoolSize());
    Assertions.assertEquals(20, jobExecutor.getMaxPoolSize());
    Assertions.assertEquals(50, jobExecutor.getQueueSize());
    Assertions.assertEquals(7, jobExecutor.getMaxJobsPerAcquisition());
    Assertions.assertEquals(60000, jobExecutor.getLockTimeInMillis());
    Assertions.assertEquals(2000, jobExecutor.getWaitTimeInMillis());
    Assertions.assertEquals(30000, jobExecutor.getMaxWait());
    Assertions.assertEquals(1.5f, jobExecutor.getWaitIncreaseFactor());
    Assertions.assertEquals(100, jobExecutor.getBackoffTimeInMillis());
    Assertions.assertEquals(5000, jobExecutor.getMaxBackoff());
    Assertions.assertEquals(50, jobExecutor.getBackoffDecreaseThreshold());
    Assertions.assertTrue(configuration.isJobExecutorAcquireByPriority());
    Assertions.assertTrue(configuration.isJobExecutorPreferTimerJobs());
    Assertions.assertEquals(10L, configuration.getJobExecutorPriorityRangeMin());
    Assertions.assertEquals(90L, configuration.getJobExecutorPriorityRangeMax());
    // the sleep keeps its order by due date behind the priority
    Assertions.assertTrue(configuration.isJobExecutorAcquireByDueDate());

  }

}
