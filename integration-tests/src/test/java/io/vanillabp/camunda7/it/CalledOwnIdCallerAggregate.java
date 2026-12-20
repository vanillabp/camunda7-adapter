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
 * The aggregate of the workflow which hands every variable to a process with an aggregate of
 * its own. The id of this aggregate is one of them. On Camunda 8 a call activity hands every
 * variable over by default.
 */
@Entity
@Table(name = "C7_CALLED_OWN_ID_CALLER")
@Getter
@Setter
public class CalledOwnIdCallerAggregate {

  /**
   * An id range of its own. The Camunda business key is the aggregate's id, so the id spaces
   * of the test aggregates must not overlap.
   */
  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "c7CalledOwnIdCallerSeq")
  @SequenceGenerator(name = "c7CalledOwnIdCallerSeq", initialValue = 1030000, allocationSize = 1)
  private Long id;

}
