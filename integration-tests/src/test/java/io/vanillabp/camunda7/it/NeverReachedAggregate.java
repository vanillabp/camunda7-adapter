package io.vanillabp.camunda7.it;

import java.util.List;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

/**
 * The aggregate of the two processes in which a method may name an element it never runs in.
 */
@Entity
@Table(name = "C7_NEVER_REACHED_TEST")
@Getter
@Setter
public class NeverReachedAggregate {

  @Id
  private String id;

  /** What the subprocess iterates. */
  public List<String> getOrders() {

    return List.of("first", "second");

  }

}
