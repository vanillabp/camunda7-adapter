package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.support.TransactionTemplate;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A <code>&#64;WorkflowTask</code> method serves an event which throws a message, in the middle
 * of a process and at its end. Such an event does what a service task does, so every outcome of a
 * method is run here at both kinds of event, on the engine and with its job executor.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7MessageEventIT {

  @Test
  @DisplayName("Both events run their method, and a message is sent once although what follows it fails")
  public void bothEventsRunTheirMethod() throws Exception {

    try (var application = boot("both", "by-adapter")) {
      final var id = application
          .getBean(TransactionTemplate.class)
          .execute(status -> application
              .getBean(MessageEventWorkflowService.class)
              .start(new MessageEventAggregate())
              .getId());

      awaitTheEnd(application, id);

      assertEquals("informed|goodbye", results(application, id));
      final var customers = application.getBean(InformedCustomers.class);
      assertEquals(2, customers.connectionsTried(), "the throw event failed once and was repeated");
      assertEquals(1, customers.messagesSent(), "the gateway behind the first message was repeated alone");
      assertEquals(2, customers.goodbyesTried(), "the end event failed once and was repeated on its own");
    }

  }

  @Test
  @DisplayName("@TaskId keeps both events open until the application completes them")
  public void bothEventsStayOpen() throws Exception {

    try (var application = boot("open", "by-adapter")) {
      final var id = start(application, "MessageEventOpenProcess");

      awaitResults(application, id, "created");
      assertEquals(List.of("MEO_Throw"), whereItWaits(application, id));
      work(application, id, application.getBean(MessageEventWorkflowService.class)::receiptArrived);

      awaitResults(application, id, "created|created");
      assertEquals(List.of("MEO_End"), whereItWaits(application, id));
      work(application, id, application.getBean(MessageEventWorkflowService.class)::receiptArrived);

      awaitTheEnd(application, id);
      assertEquals("created|created", results(application, id), "completing an event is no cancelation of it");
    }

  }

  @ParameterizedTest
  @ValueSource(strings = {
      "by-adapter", "use-prefix"
  })
  @DisplayName("An error of either event reaches the subprocess around it, and cancelTask an event subprocess")
  public void anErrorIsCaughtAroundTheEvent(
      final String nameClashAvoidance) throws Exception {

    try (var application = boot("error-"
        + nameClashAvoidance, nameClashAvoidance)) {
      final var id = start(application, "MessageEventErrorProcess");

      awaitResults(application, id, "refused|refused|created");
      assertEquals(List.of("MEE_Open"), whereItWaits(application, id));
      work(application, id, application.getBean(MessageEventWorkflowService.class)::messageLost);

      awaitTheEnd(application, id);
      assertEquals("refused|refused|created|canceled|handled", results(application, id));
    }

  }

  @Test
  @DisplayName("cancelTask at an open end event reaches an event subprocess")
  public void anOpenEndEventIsCanceledByTheApplication() throws Exception {

    try (var application = boot("lost-at-the-end", "by-adapter")) {
      final var id = start(application, "MessageEventLostAtTheEndProcess");

      awaitResults(application, id, "created");
      assertEquals(List.of("MEL_Open"), whereItWaits(application, id));
      work(application, id, application.getBean(MessageEventWorkflowService.class)::messageLost);

      awaitTheEnd(application, id);
      assertEquals("created|canceled|handled", results(application, id));
    }

  }

  @ParameterizedTest
  @ValueSource(strings = {
      "MessageEventUncaughtProcess", "MessageEventUncaughtAtTheEndProcess"
  })
  @DisplayName("An error nobody catches ends the workflow, as at a service task")
  public void anErrorNobodyCatchesEndsTheWorkflow(
      final String bpmnProcessId) throws Exception {

    try (var application = boot(bpmnProcessId, "by-adapter")) {
      final var id = start(application, bpmnProcessId);

      awaitTheEnd(application, id);

      assertEquals("refused", results(application, id));
    }

  }

  @Test
  @DisplayName("Two open events hear that they are canceled")
  public void openEventsAreToldAboutTheirCancelation() throws Exception {

    try (var application = boot("cancel", "by-adapter")) {
      final var id = start(application, "MessageEventCancelProcess");

      awaitResults(application, id, "created|created");
      work(application, id, application.getBean(MessageEventWorkflowService.class)::stopInforming);

      awaitTheEnd(application, id);
      assertEquals("created|created|canceled|canceled", results(application, id));
    }

  }

  @Test
  @DisplayName("Both events are told the round of the subprocess around them, and their task parameter")
  public void bothEventsAreToldTheRound() throws Exception {

    try (var application = boot("rounds", "by-adapter")) {
      final var id = start(application, "MessageEventRoundsProcess");

      awaitTheEnd(application, id);

      assertEquals("anna 0/2 mail|anna 0/2 mail|ben 1/2 mail|ben 1/2 mail", results(application, id));
    }

  }

  @Test
  @DisplayName("An event which names a bean and has no method ends the start, and the message names the event")
  public void anEventWithoutAMethodEndsTheStart() {

    final var failure = assertThrows(RuntimeException.class, () -> bootWithTheBean("bean-refused").close());

    var cause = (Throwable) failure;
    while (cause.getCause() != null) {
      cause = cause.getCause();
    }
    final var message = cause.getMessage();
    assertTrue(message.contains("'MEB_Inform'"), message);
    assertTrue(
        message.contains(
            "vanillabp.workflow-modules.c7-it.workflows.MessageEventBeanProcess.tasks.MEB_Inform.implemented-externally=true"),
        message);

  }

  @Test
  @DisplayName("The line of the message lets the bean send the message")
  public void theBeanServesAnEventWhichIsMarked() throws Exception {

    try (var application = bootWithTheBean(
        "bean-marked",
        "--vanillabp.workflow-modules.c7-it.workflows.MessageEventBeanProcess.tasks.MEB_Inform.implemented-externally=true")) {
      final var id = application
          .getBean(TransactionTemplate.class)
          .execute(status -> application
              .getBean(MessageEventBeanWorkflowService.class)
              .start(new MessageEventAggregate())
              .getId());

      awaitTheEnd(application, id);

      assertEquals(1, application.getBean(InformedCustomers.class).messagesSent());
    }

  }

  // --- the application ---

  private static ConfigurableApplicationContext boot(
      final String database,
      final String nameClashAvoidance) {

    return run(
        "message-event",
        database,
        "--vanillabp.adapters.c7.name-clash-avoidance="
            + nameClashAvoidance);

  }

  private static ConfigurableApplicationContext bootWithTheBean(
      final String database,
      final String... properties) {

    return run("message-event-bean", database, properties);

  }

  private static ConfigurableApplicationContext run(
      final String scenario,
      final String database,
      final String... properties) {

    final var arguments = new java.util.ArrayList<>(List.of(properties));
    // a gateway and an event of these models name a bean
    arguments.add("--vanillabp.adapters.c7.beans-in-expressions=true");
    arguments.add("--spring.profiles.active="
        + scenario);
    arguments.add("--vanillabp.workflow-modules.c7-it.adapters.c7.resources-location=classpath*:c7-it/"
        + scenario);
    arguments.add("--spring.datasource.url=jdbc:h2:mem:c7-message-event-%s;DB_CLOSE_DELAY=-1".formatted(database));
    return new SpringApplicationBuilder(TestApplication.class)
        .web(WebApplicationType.NONE)
        .run(arguments.toArray(String[]::new));

  }

  /**
   * Starts one of the processes which are not the primary one of the workflow service. Only the
   * engine can do that.
   */
  private static Long start(
      final ConfigurableApplicationContext application,
      final String bpmnProcessId) {

    return application
        .getBean(TransactionTemplate.class)
        .execute(status -> {
          final var id = application
              .getBean(MessageEventRepository.class)
              .save(new MessageEventAggregate())
              .getId();
          final var definition = application
              .getBean(RepositoryService.class)
              .createProcessDefinitionQuery()
              .processDefinitionKeyLike("%"
                  + bpmnProcessId)
              .singleResult();
          application
              .getBean(RuntimeService.class)
              .startProcessInstanceById(
                  definition.getId(),
                  String.valueOf(id),
                  java.util.Map.of("items", List.of("anna", "ben")));
          return id;
        });

  }

  private static void work(
      final ConfigurableApplicationContext application,
      final Long id,
      final Consumer<MessageEventAggregate> work) {

    application
        .getBean(TransactionTemplate.class)
        .executeWithoutResult(status -> work
            .accept(application.getBean(MessageEventRepository.class).findById(id).orElseThrow()));

  }

  private static String results(
      final ConfigurableApplicationContext application,
      final Long id) {

    return application
        .getBean(MessageEventRepository.class)
        .findById(id)
        .orElseThrow()
        .getResults();

  }

  private static List<String> whereItWaits(
      final ConfigurableApplicationContext application,
      final Long id) {

    final var runtime = application.getBean(RuntimeService.class);
    return runtime
        .getActiveActivityIds(runtime
            .createProcessInstanceQuery()
            .processInstanceBusinessKey(String.valueOf(id))
            .singleResult()
            .getId());

  }

  private static void awaitResults(
      final ConfigurableApplicationContext application,
      final Long id,
      final String expected) throws Exception {

    await(application, () -> expected.equals(results(application, id)), () -> "'%s' instead of '%s'"
        .formatted(results(application, id), expected));

  }

  private static void awaitTheEnd(
      final ConfigurableApplicationContext application,
      final Long id) throws Exception {

    await(
        application,
        () -> application
            .getBean(ProcessEngine.class)
            .getHistoryService()
            .createHistoricProcessInstanceQuery()
            .processInstanceBusinessKey(String.valueOf(id))
            .finished()
            .count() > 0,
        () -> "the workflow did not end, its results are '%s'".formatted(results(application, id)));

  }

  private static void await(
      final ConfigurableApplicationContext application,
      final BooleanSupplier condition,
      final java.util.function.Supplier<String> whatIsWrong) throws Exception {

    final var deadline = System.currentTimeMillis() + 60_000;
    while (!condition.getAsBoolean()) {
      if (System.currentTimeMillis() > deadline) {
        throw new AssertionError("%s. Incidents: %s"
            .formatted(
                whatIsWrong.get(),
                application
                    .getBean(RuntimeService.class)
                    .createIncidentQuery()
                    .list()
                    .stream()
                    .map(incident -> incident.getActivityId()
                        + ": "
                        + incident.getIncidentMessage())
                    .toList()));
      }
      Thread.sleep(100);
    }

  }

}
