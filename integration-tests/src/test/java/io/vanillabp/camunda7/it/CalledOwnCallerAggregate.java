package io.vanillabp.camunda7.it;

import io.vanillabp.spi.service.NoSyncWithBPMS;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * The aggregate of the workflow whose call activity calls a process with an aggregate of its
 * own. The test reads {@link #endedAs} and {@link #endsHeard}, which the
 * <code>&#64;WorkflowEnded</code> method writes.
 */
@Entity
@Table(name = "C7_CALLED_OWN_CALLER")
@Getter
@Setter
public class CalledOwnCallerAggregate {

  /**
   * An id range of its own. The Camunda business key is the aggregate's id, so the id spaces
   * of the test aggregates must not overlap.
   */
  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "c7CalledOwnCallerSeq")
  @SequenceGenerator(name = "c7CalledOwnCallerSeq", initialValue = 1010000, allocationSize = 1)
  private Long id;

  /**
   * How long the called process waits at its timer. It is shared with the engine, and the
   * call activity hands it to the called process. So a test decides whether the called
   * process ends at once or waits.
   */
  private String childWaitsFor;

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
