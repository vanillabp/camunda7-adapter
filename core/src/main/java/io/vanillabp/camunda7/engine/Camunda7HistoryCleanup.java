package io.vanillabp.camunda7.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.history.HistoryLevel;

/**
 * Checks the keys below <code>vanillabp.adapters.&lt;id&gt;.history-cleanup</code> and hands them to
 * an engine which is about to be built, on both platforms. The keys are described in
 * {@link Camunda7HistoryCleanupProperties}.
 * <p>
 * The history time to live alone deletes nothing. It only says from when on the history of an ended
 * workflow may go. A job of the engine deletes it, and the engine creates that job only where a
 * window for it is configured. So without a window the history grows without a limit, and the start
 * says so.
 */
public final class Camunda7HistoryCleanup {

  /** The most jobs the engine accepts. */
  private static final int MOST_JOBS = 8;

  private static final Pattern TIME_OF_DAY = Pattern.compile("([01]\\d|2[0-3]):[0-5]\\d");

  /** What YAML makes of a time from 10:00 on which stands there without quotes. */
  private static final Pattern NUMBER = Pattern.compile("\\d{1,4}");

  private static final int MINUTES_PER_HOUR = 60;

  private static final int MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR;

  private Camunda7HistoryCleanup() {
    // static helper
  }

  /**
   * Says what is wrong with the keys. Each problem names its key and what to write instead.
   *
   * @param adapterId The adapter id whose engine is being built
   * @param properties The adapter id's keys
   * @return The problems, empty where there are none
   */
  public static List<String> problemsOf(
      final String adapterId,
      final Camunda7HistoryCleanupProperties properties) {

    final var problems = new ArrayList<String>();
    final var start = keyOf(adapterId, "window-start");
    final var end = keyOf(adapterId, "window-end");
    whatIsWrongWithTheTime(start, properties.getWindowStart()).ifPresent(problems::add);
    whatIsWrongWithTheTime(end, properties.getWindowEnd()).ifPresent(problems::add);
    if ((properties.getWindowStart() != null) && (properties.getWindowEnd() == null)) {
      problems.add(theOtherHalfIsMissing(start, end));
    }
    if ((properties.getWindowEnd() != null) && (properties.getWindowStart() == null)) {
      problems.add(theOtherHalfIsMissing(end, start));
    }

    final var jobs = properties.getDegreeOfParallelism();
    if (jobs != null) {
      final var key = keyOf(adapterId, "degree-of-parallelism");
      if ((jobs < 1) || (jobs > MOST_JOBS)) {
        problems.add("'%s' is %d. Write a number from 1 to %d.".formatted(key, jobs, MOST_JOBS));
      }
      if ((properties.getWindowStart() == null) && (properties.getWindowEnd() == null)) {
        problems
            .add("'%s' is set, but the engine cleans up only within a window. Add '%s' and '%s', or remove the key."
                .formatted(key, start, end));
      }
    }
    return problems;

  }

  /**
   * Hands the keys to the engine. A key which is not set leaves the setting of the engine alone, so
   * an engine plugin can still set it. Call {@link #problemsOf} first.
   *
   * @param configuration The engine configuration, before the engine is built
   * @param properties The adapter id's keys
   */
  public static void applyTo(
      final ProcessEngineConfigurationImpl configuration,
      final Camunda7HistoryCleanupProperties properties) {

    if (properties.getWindowStart() != null) {
      configuration.setHistoryCleanupBatchWindowStartTime(properties.getWindowStart().trim());
      configuration.setHistoryCleanupBatchWindowEndTime(properties.getWindowEnd().trim());
    }
    if (properties.getDegreeOfParallelism() != null) {
      configuration.setHistoryCleanupDegreeOfParallelism(properties.getDegreeOfParallelism());
    }

  }

  /**
   * Says that the time to live of the history has no effect, where the engine never cleans up. It
   * reads the engine which was built, so a window which an engine plugin set counts as well.
   *
   * @param adapterId The adapter id whose engine was built
   * @param configuration The configuration of that engine
   * @return What to log, empty where the engine cleans up, where it writes no history, and where
   *         somebody switched the cleanup off for this engine
   */
  public static Optional<String> whyNothingIsDeleted(
      final String adapterId,
      final ProcessEngineConfigurationImpl configuration) {

    if (!configuration.isHistoryCleanupEnabled() || HistoryLevel.HISTORY_LEVEL_NONE
        .equals(configuration.getHistoryLevel()) || configuration
            .getBatchWindowManager()
            .isBatchWindowConfigured(configuration)) {
      return Optional.empty();
    }
    return Optional
        .of("""
            Camunda 7 adapter '%s': the history has a time to live of '%s', but nothing deletes it when that time \
            is over. The engine cleans up only within a window, and none is configured. So the history grows \
            without a limit. Write the window as times of the day in quotes, such as '%s: "22:00"' and \
            '%s: "05:00"'. You can ignore this if you delete the history in another way."""
            .formatted(
                adapterId,
                configuration.getHistoryTimeToLive(),
                keyOf(adapterId, "window-start"),
                keyOf(adapterId, "window-end")));

  }

  private static Optional<String> whatIsWrongWithTheTime(
      final String key,
      final String text) {

    if ((text == null) || TIME_OF_DAY.matcher(text.trim()).matches()) {
      return Optional.empty();
    }
    final var value = text.trim();
    if (value.isEmpty()) {
      return Optional.of("'%s' is empty. Write a time of the day as HH:mm, such as \"22:00\".".formatted(key));
    }
    if (NUMBER.matcher(value).matches()) {
      final var minutes = Integer.parseInt(value);
      // YAML 1.1 reads 22:00 as 22 times 60. That happens from 10:00 on
      if ((minutes >= 10 * MINUTES_PER_HOUR) && (minutes < MINUTES_PER_DAY)) {
        return Optional
            .of(
                "'%s' is %s. YAML reads a time without quotes as a number of minutes. Write it in quotes: \"%02d:%02d\"."
                    .formatted(key, value, minutes / MINUTES_PER_HOUR, minutes % MINUTES_PER_HOUR));
      }
    }
    return Optional
        .of("'%s' is '%s', which is no time of the day. Write it as HH:mm, from \"00:00\" to \"23:59\"."
            .formatted(key, value));

  }

  private static String theOtherHalfIsMissing(
      final String set,
      final String missing) {

    return "'%s' is set, but '%s' is not. A window needs both. Add the missing key, or remove the other one."
        .formatted(set, missing);

  }

  private static String keyOf(
      final String adapterId,
      final String key) {

    return "vanillabp.adapters.%s.history-cleanup.%s".formatted(adapterId, key);

  }

}
