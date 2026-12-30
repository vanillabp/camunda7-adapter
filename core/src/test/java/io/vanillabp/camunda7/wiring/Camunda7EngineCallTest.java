package io.vanillabp.camunda7.wiring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import io.vanillabp.integration.spi.observability.DebugTrail;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * What a call of the engine writes into the trail, and what it costs where nobody reads it.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7EngineCallTest {

  private final Logger trail = (Logger) LoggerFactory.getLogger(DebugTrail.LOGGER_NAME);

  private final ListAppender<ILoggingEvent> logged = new ListAppender<>();

  private Level levelBefore;

  @BeforeEach
  public void readTheTrail() {

    levelBefore = trail.getLevel();
    trail.setLevel(Level.DEBUG);
    logged.start();
    trail.addAppender(logged);

  }

  @AfterEach
  public void leaveTheTrailAsItWas() {

    trail.detachAppender(logged);
    trail.setLevel(levelBefore);

  }

  private List<String> lines() {

    return logged.list.stream().map(ILoggingEvent::getFormattedMessage).toList();

  }

  @Test
  @DisplayName("A question is written with its answer")
  public void aQuestionAndItsAnswer() {

    assertEquals(
        42,
        Camunda7EngineCall.ask(() -> 42, answer -> "found %d".formatted(answer), "count the tasks of '{}'", "4711"));

    assertEquals(List.of("CALLING_BPMS: count the tasks of '4711' []", "BPMS_ANSWERED: found 42 []"), lines());

  }

  @Test
  @DisplayName("A refused command names the class of the exception and not its message")
  public void aRefusedCommand() {

    final var refusal = new IllegalStateException("personal data of Jane Doe");

    assertSame(refusal, assertThrows(IllegalStateException.class, () -> Camunda7EngineCall.tell(() -> {
      throw refusal;
    }, "complete the task '{}'", "4711")));

    assertEquals(
        List
            .of(
                "CALLING_BPMS: complete the task '4711' []",
                "BPMS_REFUSED: java.lang.IllegalStateException []"),
        lines());

  }

  @Test
  @DisplayName("Where nobody reads the trail, the answer is not even described")
  public void nothingIsDescribedForNobody() {

    trail.setLevel(Level.INFO);
    final var described = new AtomicBoolean();

    assertEquals("answer", Camunda7EngineCall.ask(() -> "answer", answer -> {
      described.set(true);
      return answer;
    }, "ask"));

    assertFalse(described.get());
    assertEquals(List.of(), lines());

  }

}
