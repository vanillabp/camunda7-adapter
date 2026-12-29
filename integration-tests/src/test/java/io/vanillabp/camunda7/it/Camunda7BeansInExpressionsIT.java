package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.camunda.bpm.engine.ManagementService;
import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.runtime.Incident;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.support.TransactionTemplate;

import io.vanillabp.integration.test.utils.CapturedOutput;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The key <code>vanillabp.adapters.&lt;id&gt;.beans-in-expressions</code> against a real engine,
 * and across an upgrade of the application.
 * <p>
 * Version 1 of the process names a Spring bean in an input mapping, in a listener and in the
 * condition of a conditional event. Version 2 names none. The generations of the application share
 * one in-memory database, which <code>DB_CLOSE_DELAY=-1</code> keeps alive. So a workflow of
 * version 1 meets an engine which does not resolve beans any more, as it does where an application
 * takes the new release with workflows running.
 */
@ExtendWith(SuppressOutputExtension.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class Camunda7BeansInExpressionsIT {

  private static final String KEY = "vanillabp.adapters.c7.beans-in-expressions";

  private static final String WITH_THE_KEY = "--"
      + KEY
      + "=true";

  /** The workflow of version 1 which is still running when the application is upgraded. */
  private static Long runningOnVersionOne;

  @Test
  @Order(1)
  @DisplayName("Without the key a model which names a bean ends the start, and the message names the places and the key")
  public void aModelWhichNamesABeanEndsTheStart() {

    final var failure = assertThrows(RuntimeException.class, () -> boot("refused", "v1").close());

    var cause = (Throwable) failure;
    while (cause.getCause() != null) {
      cause = cause.getCause();
    }
    final var message = cause.getMessage();
    assertTrue(
        message.contains("Workflow module 'c7-it' has expressions which name Spring beans:\nBPMN process "
            + "'BeanExpressionProcess' (file "),
        message);
    assertTrue(
        message.contains(
            "element 'BE_Input': the expression '${visitorsBook.page()}' names the bean 'visitorsBook' (class "
                + VisitorsBook.class.getName()
                + ")"),
        message);
    assertTrue(message.contains("element 'BE_Listener': the expression '${visitorsBook}' names"), message);
    assertTrue(message.contains("element 'BE_Condition': the expression '${visitorsBook.open()}' names"), message);
    assertTrue(message.contains("'"
        + KEY
        + ": true'"), message);

  }

  @Test
  @Order(2)
  @DisplayName("With the key the engine reaches the bean at every place, as before")
  public void withTheKeyTheBeanIsReached() throws Exception {

    try (var application = boot("upgrade", "v1", WITH_THE_KEY)) {
      final var id = start(application);
      runningOnVersionOne = start(application);
      awaitUntil(() -> waitingForTheMessage(application) == 2, "the workflows did not reach their message");

      continueWorkflow(application, id);

      awaitUntil(() -> hasEnded(application, id), "the workflow did not end");
      assertTrue(isServed(application, id), "the method of the task has to run as well");
      assertEquals(3, application.getBean(VisitorsBook.class).visits(), "one visit per place");
    }

  }

  @Test
  @Order(3)
  @DisplayName("After an upgrade without the key, a workflow of the old version fails at each place and says why")
  public void aWorkflowOfTheOldVersionFailsAndSaysWhy(
      final CapturedOutput output) throws Exception {

    assertNotNull(runningOnVersionOne, "the workflow of the case before has to exist");

    try (var application = boot("upgrade", "v2")) {
      final var logged = output.getAllOfThisTest();
      assertTrue(
          logged.contains("Version '1' of BPMN process 'BeanExpressionProcess' (workflow module 'c7-it') names Spring "
              + "beans in its expressions, and 1 workflow still runs on it"),
          () -> "the start has to name the version before a workflow runs into it: "
              + logged);

      continueWorkflow(application, runningOnVersionOne);

      awaitUntil(
          () -> incidentsOf(application, runningOnVersionOne).size() == 3,
          "the three places did not end in incidents");
      final var incidents = incidentsOf(application, runningOnVersionOne);
      assertEquals(Set.of("BE_Input", "BE_Listener", "BE_JobOfTheCondition"), incidents.keySet());
      incidents
          .forEach((
              elementId,
              message) -> {
            assertTrue(message.contains("'visitorsBook' is the name of a Spring bean"), () -> elementId
                + ": "
                + message);
            assertTrue(message.contains(KEY), () -> elementId
                + ": "
                + message);
          });
      assertEquals(
          0,
          application.getBean(BeanExpressionWorkflowService.class).calls(),
          "the input mapping must not run the method of its task in place of the bean");
    }

  }

  @Test
  @Order(4)
  @DisplayName("The key lets the workflow of the old version go on")
  public void theKeyLetsTheOldWorkflowGoOn() throws Exception {

    assertNotNull(runningOnVersionOne, "the workflow of the first cases has to exist");

    try (var application = boot("upgrade", "v2", WITH_THE_KEY)) {
      final var management = application
          .getBean(ProcessEngine.class)
          .getManagementService();
      retryTheFailedJobs(management);

      awaitUntil(() -> hasEnded(application, runningOnVersionOne), "the workflow did not end");
      assertTrue(isServed(application, runningOnVersionOne), "the method of the task has to run");
    }

  }

  @Test
  @Order(5)
  @DisplayName("A workflow of a model without beans runs without the key")
  public void aModelWithoutBeansNeedsNoKey() throws Exception {

    try (var application = boot("no-beans", "v2")) {
      final var id = start(application);
      awaitUntil(() -> waitingForTheMessage(application) == 1, "the workflow did not reach its message");

      continueWorkflow(application, id);

      awaitUntil(() -> hasEnded(application, id), "the workflow did not end");
      assertTrue(isServed(application, id), "the method of the task has to run");
    }

  }

  private static void retryTheFailedJobs(
      final ManagementService management) {

    management
        .createJobQuery()
        .noRetriesLeft()
        .list()
        .forEach(job -> management.setJobRetries(job.getId(), 1));

  }

  private static Long start(
      final ConfigurableApplicationContext application) {

    return application
        .getBean(TransactionTemplate.class)
        .execute(status -> application
            .getBean(BeanExpressionWorkflowService.class)
            .startWorkflow()
            .getId());

  }

  private static void continueWorkflow(
      final ConfigurableApplicationContext application,
      final Long id) {

    application
        .getBean(TransactionTemplate.class)
        .executeWithoutResult(status -> application
            .getBean(BeanExpressionWorkflowService.class)
            .continueWorkflow(id));

  }

  private static boolean isServed(
      final ConfigurableApplicationContext application,
      final Long id) {

    return application
        .getBean(BeanExpressionRepository.class)
        .findById(id)
        .orElseThrow()
        .isServed();

  }

  private static boolean hasEnded(
      final ConfigurableApplicationContext application,
      final Long id) {

    return application
        .getBean(RuntimeService.class)
        .createProcessInstanceQuery()
        .processInstanceBusinessKey(id.toString())
        .count() == 0;

  }

  private static long waitingForTheMessage(
      final ConfigurableApplicationContext application) {

    return application
        .getBean(RuntimeService.class)
        .createEventSubscriptionQuery()
        .eventName("BeanExpressionContinue")
        .count();

  }

  private static Map<String, String> incidentsOf(
      final ConfigurableApplicationContext application,
      final Long id) {

    final var runtimeService = application.getBean(RuntimeService.class);
    final var instance = runtimeService
        .createProcessInstanceQuery()
        .processInstanceBusinessKey(id.toString())
        .singleResult();
    return runtimeService
        .createIncidentQuery()
        .processInstanceId(instance.getId())
        .list()
        .stream()
        .collect(Collectors.toMap(Incident::getActivityId, Incident::getIncidentMessage, (
            first,
            second) -> first));

  }

  /**
   * Waits for something which the job executor of the engine has to bring about. The deadline is
   * generous on purpose, because this class shares its machine with other engines.
   */
  private static void awaitUntil(
      final java.util.function.BooleanSupplier condition,
      final String whatDidNotHappen) throws Exception {

    final var deadline = System.currentTimeMillis() + 60_000;
    while (!condition.getAsBoolean()) {
      if (System.currentTimeMillis() > deadline) {
        throw new AssertionError(whatDidNotHappen);
      }
      Thread.sleep(100);
    }

  }

  private static ConfigurableApplicationContext boot(
      final String database,
      final String bpmnVersion,
      final String... properties) {

    final var arguments = new java.util.ArrayList<>(java.util.List.of(properties));
    arguments.add("--spring.profiles.active=bean-expression");
    arguments.add("--spring.datasource.url=jdbc:h2:mem:c7-bean-expression-%s;DB_CLOSE_DELAY=-1".formatted(database));
    // a later generation continues on the aggregates of the one before
    arguments.add("--spring.jpa.hibernate.ddl-auto=update");
    arguments
        .add("--vanillabp.workflow-modules.c7-it.adapters.c7.resources-location=classpath*:c7-it/bean-expression/%s"
            .formatted(bpmnVersion));
    return new SpringApplicationBuilder(TestApplication.class).run(arguments.toArray(String[]::new));

  }

}
