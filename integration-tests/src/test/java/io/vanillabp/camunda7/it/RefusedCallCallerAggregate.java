package io.vanillabp.camunda7.it;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * The aggregate of the workflow whose start fails, because the core refuses the process it calls.
 */
@Entity
@Table(name = "C7_REFUSED_CALL_CALLER")
@Getter
@Setter
public class RefusedCallCallerAggregate {

  /**
   * An id range of its own. The Camunda business key is the aggregate's id, so the id spaces
   * of the test aggregates must not overlap.
   */
  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "c7RefusedCallCallerSeq")
  @SequenceGenerator(name = "c7RefusedCallCallerSeq", initialValue = 1510000, allocationSize = 1)
  private Long id;

}
