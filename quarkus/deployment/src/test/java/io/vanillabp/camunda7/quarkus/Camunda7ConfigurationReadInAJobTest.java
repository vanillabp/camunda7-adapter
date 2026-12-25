package io.vanillabp.camunda7.quarkus;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.camunda7.quarkus.jobconfiguration.ConfiguredWorkflowService;
import io.vanillabp.camunda7.quarkus.jobconfiguration.LimitsOfTheModule;
import io.vanillabp.camunda7.quarkus.jobconfiguration.ServiceReadingTheConfiguration;
import io.vanillabp.camunda7.quarkus.workflowended.EndedAggregate;
import io.vanillabp.camunda7.quarkus.workflowended.EndedPersistence;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import jakarta.inject.Inject;
import jakarta.persistence.EntityManager;
import jakarta.transaction.UserTransaction;

/**
 * The job executor runs a job with the class loader of the application, not with the one of the
 * engine classes. In a test and in dev mode Quarkus loads the two with different class loaders,
 * and it finds the configuration by the class loader of the current thread. So a task which is
 * the first to use a configured service failed with "No configuration is available for this
 * class loader".
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7ConfigurationReadInAJobTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(EndedAggregate.class)
          .addClass(EndedPersistence.class)
          .addClass(ConfiguredWorkflowService.class)
          .addClass(ServiceReadingTheConfiguration.class)
          .addClass(LimitsOfTheModule.class)
          .addAsResource("application.yaml")
          .addAsResource("c7-ended/processes/ended-process.bpmn", "c7-test/processes/ended-process.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"))
      .overrideRuntimeConfigKey("quarkus.datasource.jdbc.url", "jdbc:h2:mem:c7-config-in-a-job;DB_CLOSE_DELAY=-1");

  @Inject
  ConfiguredWorkflowService workflowService;

  @Inject
  EntityManager entityManager;

  @Inject
  UserTransaction userTransaction;

  @Test
  @DisplayName("A task may be the first to call a service which reads the configuration")
  public void theFirstCallOfAConfiguredServiceComesFromAJob() throws Exception {

    userTransaction.begin();
    final Long aggregateId;
    try {
      aggregateId = workflowService
          .startWorkflow()
          .getId();
      userTransaction.commit();
    } catch (final Exception e) {
      userTransaction.rollback();
      throw e;
    }

    final var deadline = System.currentTimeMillis() + 15000;
    String content = null;
    while ((content == null) && (System.currentTimeMillis() < deadline)) {
      Thread.sleep(100);
      userTransaction.begin();
      try {
        content = entityManager
            .find(EndedAggregate.class, aggregateId)
            .getContent();
      } finally {
        userTransaction.commit();
      }
    }

    Assertions.assertEquals("score:100", content, "the task did not get the configuration of the application");

  }

}
