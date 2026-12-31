package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.BooleanSupplier;

import org.camunda.bpm.engine.RuntimeService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.transaction.support.TransactionTemplate;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * An application calls other systems through
 * {@link io.vanillabp.integration.spi.IdempotentCalls}, in a loop, on the datasource of the
 * application. The engine repeats a task after a rollback with the same job, so the call is not made
 * again. The next round has a job of its own, so there the call is made.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7RepeatedCallsIT {

  @Test
  @DisplayName("A retry does not repeat the call of a task, and the next round of a loop makes it again")
  public void aRetryIsNoNewRound() throws Exception {

    try (var application = new SpringApplicationBuilder(TestApplication.class)
        .web(WebApplicationType.NONE)
        .run(
            "--spring.profiles.active=repeated-calls",
            "--vanillabp.workflow-modules.c7-it.adapters.c7.resources-location=classpath*:c7-it/repeated-calls",
            "--spring.datasource.url=jdbc:h2:mem:c7-repeated-calls;DB_CLOSE_DELAY=-1")) {
      final var service = application.getBean(RepeatedCallsWorkflowService.class);
      final var transaction = application.getBean(TransactionTemplate.class);
      final var id = transaction.execute(status -> service.start().getId());

      for (final var round : new int[]{
          1, 2
      }) {
        await(() -> order(application, id).getOpenReview() != null);
        assertEquals(2 * round, service.runsOfChargeCard(), "each round runs twice, once by a retry");
        assertEquals(round, service.charges(), "the card is charged once per round");
        assertEquals(2 * round, service.runsOfReview(), "each round runs twice, once by a retry");
        assertEquals(round, service.mails(), "one mail is sent per round");
        transaction.executeWithoutResult(status -> service.reviewed(order(application, id), round == 1));
      }

      await(() -> application
          .getBean(RuntimeService.class)
          .createProcessInstanceQuery()
          .processInstanceBusinessKey(String.valueOf(id))
          .count() == 0);
    }

  }

  private static RepeatedCallsAggregate order(
      final ConfigurableApplicationContext application,
      final Long id) {

    return application
        .getBean(RepeatedCallsRepository.class)
        .findById(id)
        .orElseThrow();

  }

  private static void await(
      final BooleanSupplier condition) throws Exception {

    final var deadline = System.currentTimeMillis() + 60_000;
    while (!condition.getAsBoolean()) {
      assertTrue(System.currentTimeMillis() < deadline, "the workflow did not get there in time");
      Thread.sleep(100);
    }

  }

}
