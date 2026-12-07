package io.vanillabp.camunda7.it;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.SequenceGenerator;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;

/**
 * The aggregate of the BPMN process <code>JavaTimeInSpin</code>. It shares three values of
 * <code>java.time</code>, and it shares them one level down, inside a schedule. So they
 * travel inside one object variable, which the SPIN JSON dataformat writes and reads.
 * <p>
 * The columns have no public getters. So what reaches the engine is the schedule and
 * nothing else.
 */
@Entity
@Table(name = "C7_JAVA_TIME_AGGREGATE")
public class JavaTimeAggregate {

  @Id
  @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "c7JavaTimeSeq")
  @SequenceGenerator(name = "c7JavaTimeSeq", initialValue = 830000, allocationSize = 1)
  private Long id;

  LocalDate dueDate;

  Instant receivedAt;

  OffsetDateTime promisedAt;

  public Long getId() {

    return id;

  }

  /**
   * @return The nested value which carries the three points in time
   */
  @Transient
  public JavaTimeSchedule getSchedule() {

    return new JavaTimeSchedule(dueDate, receivedAt, promisedAt);

  }

  public void fillWithTheSample() {

    dueDate = JavaTimeSchedule.SAMPLE.getDueDate();
    receivedAt = JavaTimeSchedule.SAMPLE.getReceivedAt();
    promisedAt = JavaTimeSchedule.SAMPLE.getPromisedAt();

  }

}
