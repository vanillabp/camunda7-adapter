package io.vanillabp.camunda7.it;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * The aggregate of the workflow which hands every variable to {@code CalledNumberChildProcess}. Its
 * id is a number, as the one of the called process. The test sets it.
 */
@Entity
@Table(name = "C7_CALLED_NUMBER_CALLER")
@Getter
@Setter
public class CalledNumberCallerAggregate {

  @Id
  private Long id;

}
