package io.vanillabp.camunda7.it;

import io.vanillabp.spi.service.NoSyncWithBPMS;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * The aggregate of the called process. Its id is a number, so the id of a caller can be the id of
 * one of these by chance.
 */
@Entity
@Table(name = "C7_CALLED_NUMBER_CHILD")
@Getter
@Setter
public class CalledNumberChildAggregate {

  @Id
  private Long id;

  /** Whether the task of the called workflow ran on this aggregate. */
  @NoSyncWithBPMS
  private boolean worked;

}
