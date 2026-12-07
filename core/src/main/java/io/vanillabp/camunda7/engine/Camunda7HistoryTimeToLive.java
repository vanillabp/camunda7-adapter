package io.vanillabp.camunda7.engine;

import java.math.BigInteger;
import java.time.Duration;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Checks the key <code>vanillabp.adapters.&lt;id&gt;.history-time-to-live</code> and turns its
 * value into the form the engine reads, on both platforms.
 * <p>
 * The engine keeps the history of a process for a number of whole days. It reads a number
 * without a unit as days, and of the ISO-8601 forms only <code>P&lt;n&gt;D</code>. The key takes an
 * ISO-8601 duration only, like every other key of VanillaBP which holds a time, so that one form
 * works everywhere. A duration of whole days written in another way, such as <code>PT48H</code>,
 * reaches the engine as <code>P2D</code>. Everything else ends the start, and the message shows
 * what to write instead. See decision 76 in the repository's DECISIONS.md.
 */
public final class Camunda7HistoryTimeToLive {

  /** A number without a unit, which the engine would read as days. */
  private static final Pattern NUMBER_WITHOUT_A_UNIT = Pattern.compile("[+-]?\\d+");

  /** The short form of Spring Boot and Quarkus, such as <code>30d</code> or <code>12h</code>. */
  private static final Pattern SHORT_FORM = Pattern.compile("([+-]?\\d+)\\s*(ns|us|ms|s|m|h|d)",
      Pattern.CASE_INSENSITIVE);

  private static final long SECONDS_PER_DAY = 86_400;

  /** The engine counts the days in an <code>int</code>. */
  private static final long MOST_DAYS = Integer.MAX_VALUE;

  private Camunda7HistoryTimeToLive() {
    // static helper
  }

  /**
   * Says what is wrong with the value of the key.
   *
   * @param adapterId The adapter id whose engine is being built
   * @param text The value as it was written
   * @return A sentence which names the key and says what to write instead, empty if the value
   *         is fine
   */
  public static Optional<String> whatIsWrongWith(
      final String adapterId,
      final String text) {

    final var key = "vanillabp.adapters.%s.history-time-to-live".formatted(adapterId);
    final var value = text == null
        ? ""
        : text.trim();
    if (value.isEmpty()) {
      return Optional
          .of("'%s' is empty. Write an ISO-8601 duration of whole days such as 'P180D', or remove the key to keep the default 'P180D'."
              .formatted(key));
    }
    if (NUMBER_WITHOUT_A_UNIT.matcher(value).matches()) {
      return Optional.of(aNumberWithoutAUnit(key, value));
    }
    final var shortForm = SHORT_FORM.matcher(value);
    if (shortForm.matches()) {
      return Optional.of(aShortForm(key, value, shortForm.group(1), shortForm.group(2)));
    }
    final Duration duration;
    try {
      duration = Duration.parse(value);
    } catch (DateTimeParseException e) {
      return Optional.of(noDuration(key, value));
    }
    return whatIsWrongWithDays(key, value, duration);

  }

  /**
   * The value in the form the engine reads. Call {@link #whatIsWrongWith} first.
   *
   * @param text A value which {@link #whatIsWrongWith} accepted
   * @return The whole days as <code>P&lt;n&gt;D</code>
   */
  public static String forTheEngine(
      final String text) {

    return "P%dD".formatted(Duration.parse(text.trim()).toDays());

  }

  private static String aNumberWithoutAUnit(
      final String key,
      final String value) {

    final var days = new BigInteger(value);
    if (days.signum() < 0) {
      return "'%s' is %s, a negative number without a unit. Write an ISO-8601 duration of 'P0D' or more."
          .formatted(key, value);
    }
    if (days.compareTo(BigInteger.valueOf(MOST_DAYS)) > 0) {
      return "'%s' is %s, a number without a unit and more days than the engine can count. Write an ISO-8601 duration of at most 'P%dD'."
          .formatted(key, value, MOST_DAYS);
    }
    return "'%s' is %s, a number without a unit. The engine would read it as days, but VanillaBP reads ISO-8601 durations only. Write 'P%dD'."
        .formatted(key, value, days);

  }

  private static String aShortForm(
      final String key,
      final String value,
      final String amount,
      final String unit) {

    final Duration duration;
    try {
      duration = Duration.of(Long.parseLong(amount), switch (unit.toLowerCase(Locale.ROOT)) {
        case "ns" -> ChronoUnit.NANOS;
        case "us" -> ChronoUnit.MICROS;
        case "ms" -> ChronoUnit.MILLIS;
        case "s" -> ChronoUnit.SECONDS;
        case "m" -> ChronoUnit.MINUTES;
        case "h" -> ChronoUnit.HOURS;
        default -> ChronoUnit.DAYS;
      });
    } catch (ArithmeticException | NumberFormatException e) {
      return "'%s' is '%s', more days than the engine can count. Write an ISO-8601 duration of at most 'P%dD'."
          .formatted(key, value, MOST_DAYS);
    }
    // a short form of whole days says only that it is no ISO-8601 duration
    return whatIsWrongWithDays(key, value, duration)
        .orElseGet(() -> "'%s' is '%s'. Write it as an ISO-8601 duration: 'P%dD'."
            .formatted(key, value, duration.toDays()));

  }

  private static String noDuration(
      final String key,
      final String value) {

    // Duration.parse reads no weeks, months or years, but they are ISO-8601 as well
    final Period period;
    try {
      period = Period.parse(value);
    } catch (DateTimeParseException e) {
      return "'%s' is '%s', which is no ISO-8601 duration. Write one of whole days, such as 'P180D'."
          .formatted(key, value);
    }
    if ((period.getYears() != 0) || (period.getMonths() != 0)) {
      return "'%s' is '%s'. A month or a year has no fixed number of days, and the engine counts days. Write the days instead, such as 'P365D' for a year."
          .formatted(key, value);
    }
    if (period.isNegative()) {
      return "'%s' is '%s', which is negative. Write 'P0D' or more.".formatted(key, value);
    }
    return "'%s' is '%s'. The engine counts days, so write it as 'P%dD'.".formatted(key, value, period.getDays());

  }

  private static Optional<String> whatIsWrongWithDays(
      final String key,
      final String value,
      final Duration duration) {

    if (duration.isNegative()) {
      return Optional.of("'%s' is '%s', which is negative. Write 'P0D' or more.".formatted(key, value));
    }
    if (duration.compareTo(Duration.ofDays(MOST_DAYS)) > 0) {
      return Optional
          .of("'%s' is '%s', more days than the engine can count. Write at most 'P%dD'."
              .formatted(key, value, MOST_DAYS));
    }
    final var days = duration.toDays();
    if ((duration.toSeconds() % SECONDS_PER_DAY != 0) || (duration.getNano() != 0)) {
      return Optional
          .of(
              "'%s' is '%s'. The engine keeps history for whole days only, not for hours, minutes or seconds. Write 'P%dD' or 'P%dD'."
                  .formatted(key, value, days, days + 1));
    }
    return Optional.empty();

  }

}
