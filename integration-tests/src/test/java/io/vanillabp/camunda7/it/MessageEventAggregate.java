package io.vanillabp.camunda7.it;

import io.vanillabp.spi.service.NoSyncWithBPMS;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * The workflow aggregate of the scenarios with events which throw a message. The models read
 * nothing of it, so nothing is shared.
 */
@Entity
@NoSyncWithBPMS
@Table(name = "C7_MESSAGE_EVENT_AGGREGATE")
@Getter
@Setter
public class MessageEventAggregate {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  /** What the methods did, in order, separated by a pipe. */
  private String results = "";

  /** The id of the event which was opened last. */
  private String taskId;

  public void appendResult(
      final String result) {

    results = results.isEmpty()
        ? result
        : results
            + "|"
            + result;

  }

}
