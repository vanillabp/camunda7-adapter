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
 * The aggregate of the process whose first version names a Spring bean in its expressions.
 */
@Entity
@Table(name = "C7_BEAN_EXPRESSION_TEST")
@Getter
@Setter
public class BeanExpressionAggregate {

  /**
   * An id range of its own. The Camunda business key is the aggregate's id, so the id spaces
   * of the test aggregates must not overlap.
   */
  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "c7BeanExpressionSeq")
  @SequenceGenerator(name = "c7BeanExpressionSeq", initialValue = 1480000, allocationSize = 1)
  private Long id;

  /** Whether the method of the task ran, and its transaction was committed. */
  @NoSyncWithBPMS
  private boolean served;

}
