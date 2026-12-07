package io.vanillabp.camunda7.quarkus.javatime;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/**
 * The nested value of the <code>java.time</code> case. Jackson 2 cannot write any of these
 * three types without the module JSR310, and the SPIN JSON dataformat does not register it.
 */
public class JavaTimeSchedule {

  /**
   * The values every run writes. The offset is not the zone of the machine on purpose, so
   * a conversion to local time on the way would show.
   */
  public static final JavaTimeSchedule SAMPLE = new JavaTimeSchedule(
      LocalDate.of(2027, 3, 4), Instant.parse("2026-12-07T08:09:10.123Z"), OffsetDateTime.of(2027, 3, 4, 17, 30, 0, 0,
          ZoneOffset.ofHours(5)));

  private final LocalDate dueDate;

  private final Instant receivedAt;

  private final OffsetDateTime promisedAt;

  JavaTimeSchedule(
      final LocalDate dueDate,
      final Instant receivedAt,
      final OffsetDateTime promisedAt) {

    this.dueDate = dueDate;
    this.receivedAt = receivedAt;
    this.promisedAt = promisedAt;

  }

  public LocalDate getDueDate() {

    return dueDate;

  }

  public Instant getReceivedAt() {

    return receivedAt;

  }

  public OffsetDateTime getPromisedAt() {

    return promisedAt;

  }

}
