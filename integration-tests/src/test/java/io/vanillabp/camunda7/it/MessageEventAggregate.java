package io.vanillabp.camunda7.it;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * The workflow aggregate of the scenario with a message throw event.
 */
@Entity
@Table(name = "C7_MESSAGE_EVENT_AGGREGATE")
public class MessageEventAggregate {

  @Id
  @GeneratedValue(strategy = GenerationType.IDENTITY)
  private Long id;

  private boolean prepared;

  public Long getId() {

    return id;

  }

  public boolean isPrepared() {

    return prepared;

  }

  public void setPrepared(
      final boolean prepared) {

    this.prepared = prepared;

  }

}
