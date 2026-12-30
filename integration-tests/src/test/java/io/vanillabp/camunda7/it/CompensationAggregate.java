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
 * The workflow aggregate of the scenario with a compensation. The model reads nothing of it, so
 * nothing is shared.
 */
@Entity
@NoSyncWithBPMS
@Table(name = "C7_COMPENSATION_AGGREGATE")
@Getter
@Setter
public class CompensationAggregate {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  /** Why the room was canceled, as the model says it. Empty while nobody canceled it. */
  private String roomCanceledBecause;

  /** The task of the airline, while the cancelation of the flight is open. */
  private String openCancelationOfTheFlight;

}
