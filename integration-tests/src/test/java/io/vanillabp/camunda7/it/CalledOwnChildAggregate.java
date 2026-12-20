package io.vanillabp.camunda7.it;

import io.vanillabp.spi.service.NoSyncWithBPMS;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * The aggregate of the process which a call activity calls, while it is the process of a
 * workflow service of its own. Its id is a string, and the ids of the callers are numbers.
 * So the id of a caller can never name one of these by chance.
 */
@Entity
@Table(name = "C7_CALLED_OWN_CHILD")
@Getter
@Setter
public class CalledOwnChildAggregate {

  @Id
  private String id;

  /** The start event the engine reported when it started this workflow. */
  @NoSyncWithBPMS
  private String startedAt;

  /** Whether the task of this workflow ran. */
  @NoSyncWithBPMS
  private boolean worked;

  /** The kind and the end event id the application was told, as one string. */
  @NoSyncWithBPMS
  private String endedAs;

  /** How often the application was told that this workflow ended. */
  @NoSyncWithBPMS
  private int endsHeard;

}
