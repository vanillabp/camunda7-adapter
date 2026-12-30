package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
 * An application on Spring Boot compensates two tasks, with the job executor running. Every
 * compensation handler has a transaction of its own, so a handler which fails does not send the
 * other one back to work.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7CompensationIT {

  @Test
  @DisplayName("A compensation handler which fails is repeated alone, and one with a @TaskId stays open")
  public void aFailingHandlerIsRepeatedAlone() throws Exception {

    try (var application = new SpringApplicationBuilder(TestApplication.class)
        .web(WebApplicationType.NONE)
        .run(
            "--spring.profiles.active=compensation",
            "--vanillabp.workflow-modules.c7-it.adapters.c7.resources-location=classpath*:c7-it/compensation",
            "--spring.datasource.url=jdbc:h2:mem:c7-compensation;DB_CLOSE_DELAY=-1")) {
      final var service = application.getBean(CompensationWorkflowService.class);
      final var transaction = application.getBean(TransactionTemplate.class);
      final var id = transaction.execute(status -> service.start(new CompensationAggregate()).getId());

      await(() -> {
        final var trip = trip(application, id);
        return (trip.getRoomCanceledBecause() != null) && (trip.getOpenCancelationOfTheFlight() != null);
      });

      assertEquals("no visa", trip(application, id).getRoomCanceledBecause());
      assertEquals(3, service.callsToTheHotel(), "the hotel did not answer twice");
      assertEquals(1, service.callsToTheAirline(), "and nobody asked the airline again because of that");
      assertNotNull(workflow(application, id), "the workflow waits for the airline");

      transaction.executeWithoutResult(status -> service.theAirlineConfirms(trip(application, id)));

      await(() -> workflow(application, id) == null);
    }

  }

  private static CompensationAggregate trip(
      final ConfigurableApplicationContext application,
      final Long id) {

    return application
        .getBean(CompensationRepository.class)
        .findById(id)
        .orElseThrow();

  }

  private static Object workflow(
      final ConfigurableApplicationContext application,
      final Long id) {

    return application
        .getBean(RuntimeService.class)
        .createProcessInstanceQuery()
        .processInstanceBusinessKey(String.valueOf(id))
        .singleResult();

  }

  private static void await(
      final BooleanSupplier condition) throws Exception {

    final var deadline = System.currentTimeMillis() + 60_000;
    while (!condition.getAsBoolean()) {
      assertTrue(System.currentTimeMillis() < deadline, "the compensation did not get there in time");
      Thread.sleep(100);
    }

  }

}
