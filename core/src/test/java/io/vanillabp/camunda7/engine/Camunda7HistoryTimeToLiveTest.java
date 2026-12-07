package io.vanillabp.camunda7.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.camunda.bpm.engine.impl.util.ParseUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The key <code>vanillabp.adapters.&lt;id&gt;.history-time-to-live</code> takes an ISO-8601
 * duration of whole days only, and reaches the engine in the one ISO form the engine reads.
 * Whether the platforms check it at the start is {@code Camunda7HistoryTimeToLiveTest} of the
 * Spring Boot module and the two tests of the Quarkus module whose names start with
 * {@code Camunda7HistoryTimeToLive}.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7HistoryTimeToLiveTest {

  private static final String ADAPTER_ID = "c7";

  private static final String KEY = "'vanillabp.adapters.c7.history-time-to-live' is ";

  @ParameterizedTest(name = "''{0}'' reaches the engine as ''{1}''")
  @CsvSource({
      "P180D, P180D", "P0D, P0D", "PT48H, P2D", "P1DT24H, P2D", "p30d, P30D", "' P7D ', P7D", "P2147483647D, P2147483647D"
  })
  @DisplayName("a duration of whole days reaches the engine in the form the engine reads")
  public void wholeDaysReachTheEngine(
      final String written,
      final String forTheEngine) {

    assertEquals(Optional.empty(), Camunda7HistoryTimeToLive.whatIsWrongWith(ADAPTER_ID, written));
    assertEquals(forTheEngine, Camunda7HistoryTimeToLive.forTheEngine(written));
    // the engine reads a value of the form P<n>D and nothing else of ISO-8601
    assertEquals(
        Integer.valueOf(forTheEngine.substring(1, forTheEngine.length() - 1)),
        ParseUtil.parseHistoryTimeToLive(forTheEngine));

  }

  @Test
  @DisplayName("the default is accepted")
  public void theDefaultIsAccepted() {

    final var defaults = new Camunda7EngineProperties();
    assertEquals(Optional.empty(), Camunda7HistoryTimeToLive.whatIsWrongWith(ADAPTER_ID, defaults
        .getHistoryTimeToLive()));
    assertEquals("P180D", Camunda7HistoryTimeToLive.forTheEngine(defaults.getHistoryTimeToLive()));

  }

  @Test
  @DisplayName("a number without a unit, which the engine would read as days, ends the start and names its ISO form")
  public void aNumberWithoutAUnitEndsTheStart() {

    assertProblem("30", KEY
        + "30, a number without a unit. The engine would read it as days, but VanillaBP reads ISO-8601 "
        + "durations only. Write 'P30D'.");
    assertProblem("+007", KEY
        + "+007, a number without a unit. The engine would read it as days, but VanillaBP reads ISO-8601 "
        + "durations only. Write 'P7D'.");
    assertProblem("-5", KEY
        + "-5, a negative number without a unit. Write an ISO-8601 duration of 'P0D' or more.");
    assertProblem("2147483648", KEY
        + "2147483648, a number without a unit and more days than the engine can count. Write an ISO-8601 "
        + "duration of at most 'P2147483647D'.");

  }

  @Test
  @DisplayName("hours, minutes and seconds end the start, because the engine counts whole days")
  public void aPartOfADayEndsTheStart() {

    assertProblem("PT36H", KEY
        + "'PT36H'. The engine keeps history for whole days only, not for hours, minutes or seconds. Write "
        + "'P1D' or 'P2D'.");
    assertProblem("PT30M", KEY
        + "'PT30M'. The engine keeps history for whole days only, not for hours, minutes or seconds. Write "
        + "'P0D' or 'P1D'.");
    assertProblem("12h", KEY
        + "'12h'. The engine keeps history for whole days only, not for hours, minutes or seconds. Write "
        + "'P0D' or 'P1D'.");

  }

  @Test
  @DisplayName("the short form of Spring Boot and Quarkus ends the start and names its ISO form")
  public void theShortFormEndsTheStart() {

    assertProblem("30d", KEY
        + "'30d'. Write it as an ISO-8601 duration: 'P30D'.");
    assertProblem("48H", KEY
        + "'48H'. Write it as an ISO-8601 duration: 'P2D'.");
    assertProblem("-1d", KEY
        + "'-1d', which is negative. Write 'P0D' or more.");
    assertProblem("99999999999999999999d", KEY
        + "'99999999999999999999d', more days than the engine can count. Write an ISO-8601 duration of at most "
        + "'P2147483647D'.");

  }

  @Test
  @DisplayName("weeks, months and years end the start: weeks with their days, months and years without")
  public void weeksMonthsAndYearsEndTheStart() {

    assertProblem("P2W", KEY
        + "'P2W'. The engine counts days, so write it as 'P14D'.");
    assertProblem("P1M", KEY
        + "'P1M'. A month or a year has no fixed number of days, and the engine counts days. Write the days "
        + "instead, such as 'P365D' for a year.");
    assertProblem("P1Y", KEY
        + "'P1Y'. A month or a year has no fixed number of days");
    assertProblem("P-1W", KEY
        + "'P-1W', which is negative. Write 'P0D' or more.");

  }

  @Test
  @DisplayName("a negative, empty, too long or unreadable value ends the start")
  public void otherWrongValuesEndTheStart() {

    assertProblem("P-1D", KEY
        + "'P-1D', which is negative. Write 'P0D' or more.");
    assertProblem("", KEY
        + "empty. Write an ISO-8601 duration of whole days such as 'P180D', or remove the key to keep the "
        + "default 'P180D'.");
    assertProblem(null, KEY
        + "empty.");
    assertProblem("P2147483648D", KEY
        + "'P2147483648D', more days than the engine can count. Write at most 'P2147483647D'.");
    assertProblem("half a year", KEY
        + "'half a year', which is no ISO-8601 duration. Write one of whole days, such as 'P180D'.");

  }

  @Test
  @DisplayName("a wrong value joins the job executor's problems in the one message of the start")
  public void aWrongValueJoinsTheOneMessage() {

    final var properties = new Camunda7EngineProperties();
    properties.setHistoryTimeToLive("30");
    properties.getJobExecutor().setCorePoolSize(0);

    final var explanation = assertThrows(
        Camunda7StartupExplanation.class,
        () -> Camunda7JobExecutorSettings.validate(ADAPTER_ID, properties, Camunda7AdditionalSettings.none(
            ADAPTER_ID)));
    // the headline does not say "job executor", because one of the keys is outside of it
    assertTrue(explanation.getDescription().startsWith(
        "Camunda 7 adapter 'c7' could not start its engine, because of these settings:"), explanation::getMessage);
    assertTrue(explanation.getMessage().contains("'vanillabp.adapters.c7.job-executor.core-pool-size' is 0."),
        explanation::getMessage);
    assertTrue(explanation.getMessage().contains(KEY
        + "30, a number without a unit."), explanation::getMessage);

  }

  @Test
  @DisplayName("with only the job executor's problems, the headline names the job executor")
  public void onlyTheJobExecutorsProblemsKeepTheirHeadline() {

    final var properties = new Camunda7EngineProperties();
    properties.getJobExecutor().setCorePoolSize(0);

    final var explanation = assertThrows(
        Camunda7StartupExplanation.class,
        () -> Camunda7JobExecutorSettings.validate(ADAPTER_ID, properties, Camunda7AdditionalSettings.none(
            ADAPTER_ID)));
    assertTrue(explanation.getDescription().startsWith(
        "Camunda 7 adapter 'c7' could not start its engine, because of its job executor settings:"),
        explanation::getMessage);

  }

  private static void assertProblem(
      final String written,
      final String expected) {

    final var problem = Camunda7HistoryTimeToLive.whatIsWrongWith(ADAPTER_ID, written);
    assertTrue(problem.isPresent(), () -> "expected '%s' to end the start".formatted(written));
    assertTrue(problem.get().contains(expected), problem::get);

  }

}
