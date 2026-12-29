package io.vanillabp.camunda7.quarkus;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.camunda7.quarkus.runtime.Camunda7QuarkusEngineRegistry;
import io.vanillabp.camunda7.quarkus.sample.TestAggregate;
import io.vanillabp.camunda7.quarkus.sample.TestAggregatePersistence;
import io.vanillabp.camunda7.quarkus.sample.TestWorkflowService;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import jakarta.inject.Inject;

/**
 * The keys below <code>vanillabp.adapters.&lt;id&gt;.history-cleanup</code> on Quarkus. They reach
 * the engine, which then schedules its cleanup jobs. The checks themselves are
 * {@code Camunda7HistoryCleanupTest} in the core.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7HistoryCleanupKeysTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(TestAggregate.class)
          .addClass(TestAggregatePersistence.class)
          .addClass(TestWorkflowService.class)
          .addAsResource("job-executor-keys/defaults.yaml", "application.yaml")
          .addAsResource("c7-test/processes/test-process.bpmn", "c7-test/processes/test-process.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"))
      .overrideConfigKey("vanillabp.adapters.c7.history-cleanup.window-start", "22:00")
      .overrideConfigKey("vanillabp.adapters.c7.history-cleanup.window-end", "05:00")
      .overrideConfigKey("vanillabp.adapters.c7.history-cleanup.degree-of-parallelism", "2");

  @Inject
  Camunda7QuarkusEngineRegistry engineRegistry;

  @Test
  public void theCleanupIsScheduled() {

    final var jobs = engineRegistry
        .engineFor("c7")
        .getProcessEngine()
        .getHistoryService()
        .findHistoryCleanupJobs();

    Assertions.assertEquals(2, jobs.size());

  }

}
