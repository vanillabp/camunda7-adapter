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
 * The aggregate of the workflow whose call activity hands its BUSINESS KEY to a process with
 * an aggregate of its own. On this engine the business key is the id of the aggregate.
 */
@Entity
@Table(name = "C7_CALLED_OWN_KEY_CALLER")
@Getter
@Setter
public class CalledOwnKeyCallerAggregate {

  /**
   * An id range of its own. The Camunda business key is the aggregate's id, so the id spaces
   * of the test aggregates must not overlap.
   */
  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "c7CalledOwnKeyCallerSeq")
  @SequenceGenerator(name = "c7CalledOwnKeyCallerSeq", initialValue = 1020000, allocationSize = 1)
  private Long id;

}
