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
 * The workflow aggregate of a loop whose tasks call other systems.
 */
@Entity
@Table(name = "C7_REPEATED_CALLS_AGGREGATE")
@Getter
@Setter
public class RepeatedCallsAggregate {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  /** The gateway behind the user task reads it. */
  private boolean anotherRound = true;

  /** The user task which is open. */
  @NoSyncWithBPMS
  private String openReview;

}
