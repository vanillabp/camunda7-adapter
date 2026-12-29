package io.vanillabp.camunda7.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The keys below <code>vanillabp.adapters.&lt;id&gt;.history-cleanup</code>: which values are
 * refused, and what a real engine makes of the others.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7HistoryCleanupTest {

  private static final String PREFIX = "vanillabp.adapters.c7.history-cleanup.";

  private ProcessEngine engine;

  @AfterEach
  public void closeTheEngine() {

    if (engine != null) {
      engine.close();
    }

  }

  private static Camunda7HistoryCleanupProperties keys(
      final String start,
      final String end,
      final Integer jobs) {

    final var properties = new Camunda7HistoryCleanupProperties();
    properties.setWindowStart(start);
    properties.setWindowEnd(end);
    properties.setDegreeOfParallelism(jobs);
    return properties;

  }

  private static List<String> problemsOf(
      final String start,
      final String end,
      final Integer jobs) {

    return Camunda7HistoryCleanup.problemsOf("c7", keys(start, end, jobs));

  }

  private ProcessEngineConfigurationImpl anEngineWith(
      final Camunda7HistoryCleanupProperties properties,
      final String historyLevel) {

    final var configuration = new StandaloneInMemProcessEngineConfiguration();
    configuration.setJdbcUrl("jdbc:h2:mem:history-cleanup-%s;DB_CLOSE_DELAY=-1".formatted(System.nanoTime()));
    configuration.setJobExecutorActivate(false);
    configuration.setHistoryTimeToLive("P180D");
    configuration.setHistory(historyLevel);
    Camunda7HistoryCleanup.applyTo(configuration, properties);
    engine = configuration.buildProcessEngine();
    return (ProcessEngineConfigurationImpl) engine.getProcessEngineConfiguration();

  }

  @Test
  @DisplayName("Nothing set, a window, and a window over midnight are fine")
  public void rightValuesAreNoProblem() {

    assertEquals(List.of(), problemsOf(null, null, null));
    assertEquals(List.of(), problemsOf("01:00", "05:30", null));
    assertEquals(List.of(), problemsOf(" 22:00 ", "05:00", 8));

  }

  @ParameterizedTest
  @CsvSource({
      "1320, 22:00", "600, 10:00", "1439, 23:59"
  })
  @DisplayName("A time YAML turned into a number is shown in quotes")
  public void aTimeWithoutQuotesIsExplained(
      final String number,
      final String time) {

    assertEquals(
        List.of(
            "'%swindow-start' is %s. YAML reads a time without quotes as a number of minutes. Write it in quotes: \"%s\"."
                .formatted(PREFIX, number, time)),
        problemsOf(number, "05:00", null));

  }

  @ParameterizedTest
  @ValueSource(strings = {
      "24:00", "7:00", "22", "2000", "22:60", "22:00Z", "10pm"
  })
  @DisplayName("What is no time of the day is refused")
  public void whatIsNoTimeIsRefused(
      final String text) {

    assertEquals(
        List.of("'%swindow-end' is '%s', which is no time of the day. Write it as HH:mm, from \"00:00\" to \"23:59\"."
            .formatted(PREFIX, text)),
        problemsOf("01:00", text, null));

  }

  @Test
  @DisplayName("An empty time, half a window and a wrong number of jobs are named")
  public void theOtherWrongValuesAreNamed() {

    assertTrue(problemsOf("", "05:00", null).getFirst().contains("window-start' is empty"));
    assertTrue(problemsOf("22:00", null, null).getFirst().contains("window-end' is not"));
    assertTrue(problemsOf(null, "05:00", null).getFirst().contains("window-start' is not"));
    assertTrue(problemsOf("22:00", "05:00", 0).getFirst().contains("is 0. Write a number from 1 to 8."));
    assertTrue(problemsOf("22:00", "05:00", 9).getFirst().contains("is 9. Write a number from 1 to 8."));
    assertTrue(problemsOf(null, null, 2).getFirst().contains("only within a window"));

  }

  @Test
  @DisplayName("A wrong value ends the start in one message with the other wrong settings of the engine")
  public void aWrongValueJoinsTheOtherSettings() {

    final var properties = new Camunda7EngineProperties();
    properties.setHistoryTimeToLive("30");
    properties.setHistoryCleanup(keys("1320", null, null));

    final var message = assertThrows(
        Camunda7StartupExplanation.class,
        () -> Camunda7JobExecutorSettings.validate("c7", properties, Camunda7AdditionalSettings.none("c7")))
        .getMessage();

    assertTrue(message.contains("history-time-to-live"), message);
    assertTrue(message.contains(PREFIX
        + "window-start"), message);
    assertTrue(message.contains(PREFIX
        + "window-end' is not"), message);

    properties.setHistoryCleanup(null);
    assertNotNull(properties.getHistoryCleanup(), "null keeps the defaults");

  }

  @Test
  @DisplayName("With a window the engine schedules one cleanup job per degree of parallelism")
  public void aWindowSchedulesTheCleanup() {

    final var configuration = anEngineWith(keys("22:00", "05:00", 3), "full");

    final var jobs = engine.getHistoryService().findHistoryCleanupJobs();
    assertEquals(3, jobs.size());
    jobs.forEach(job -> assertNotNull(job.getDuedate(), "a job without a due date never cleans up"));
    assertEquals(Optional.empty(), Camunda7HistoryCleanup.whyNothingIsDeleted("c7", configuration));

  }

  @Test
  @DisplayName("Without a window there is no job, and the start says what that means")
  public void withoutAWindowNothingIsDeleted() {

    final var configuration = anEngineWith(new Camunda7HistoryCleanupProperties(), "full");

    assertTrue(engine.getHistoryService().findHistoryCleanupJobs().isEmpty());
    final var said = Camunda7HistoryCleanup.whyNothingIsDeleted("c7", configuration).orElseThrow();
    assertTrue(said.contains("a time to live of 'P180D'"), said);
    assertTrue(said.contains(PREFIX
        + "window-start: \"22:00\"'"), said);
    assertTrue(said.contains(PREFIX
        + "window-end: \"05:00\"'"), said);

  }

  @Test
  @DisplayName("An engine which writes no history has nothing to say about it")
  public void withoutHistoryThereIsNothingToSay() {

    final var configuration = anEngineWith(new Camunda7HistoryCleanupProperties(), "none");

    assertFalse(Camunda7HistoryCleanup.whyNothingIsDeleted("c7", configuration).isPresent());

  }

}
