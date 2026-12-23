package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.camunda.bpm.engine.RuntimeService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * An event which throws a message runs code of the application. The element behind it fails, and
 * the job executor repeats it. A customer must not get the message a second time because of that.
 * <p>
 * This runs the whole application, with the job executor deciding what is repeated.
 * {@code Camunda7TransactionBoundariesTest} shows the counterpart: without the flags of this
 * adapter the engine sends the message twice.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7MessageEventIT {

  @Test
  @DisplayName("A message is sent once, although the element behind it fails and is repeated")
  public void aFailureBehindTheMessageDoesNotSendItAgain() throws Exception {

    try (var application = new SpringApplicationBuilder(TestApplication.class)
        .web(WebApplicationType.NONE)
        .run(
            "--vanillabp.workflow-modules.c7-it.adapters.c7.resources-location=classpath*:c7-it/message-event",
            "--spring.profiles.active=message-event",
            "--vanillabp.workflow-modules.c7-it.workflows.MessageEventProcess.allow-full-sync-with-bpms=true",
            "--spring.datasource.url=jdbc:h2:mem:c7-message-event-it;DB_CLOSE_DELAY=-1")) {

      application
          .getBean(TransactionTemplate.class)
          .execute(status -> application.getBean(MessageEventWorkflowService.class).start(new MessageEventAggregate()));

      final var customers = application.getBean(InformedCustomers.class);
      final var runtime = application.getBean(RuntimeService.class);
      final var deadline = System.currentTimeMillis() + 60_000;
      while ((customers.messagesSent() == 0) || (runtime.createProcessInstanceQuery().count() > 0)) {
        if (System.currentTimeMillis() > deadline) {
          throw new AssertionError("the workflow did not end within a minute");
        }
        Thread.sleep(100);
      }

      assertEquals(1, customers.messagesSent());
    }

  }

}
