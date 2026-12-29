package io.vanillabp.camunda7.engine;

/**
 * The keys below <code>vanillabp.adapters.&lt;id&gt;.history-cleanup</code>. They say when the
 * engine deletes the history whose time to live is over. Without a window the engine never does.
 * That is how version 1 behaved, so nothing is set by default.
 * <ul>
 *   <li><code>window-start</code> - the time of day the cleanup starts at, as
 *       <code>HH:mm</code>.</li>
 *   <li><code>window-end</code> - the time of day it stops at. An end which is not later than the
 *       start is on the next day.</li>
 *   <li><code>degree-of-parallelism</code> - how many jobs share the work, 1 to 8. The engine
 *       uses 1 where it is not set.</li>
 * </ul>
 * The times are times of the default time zone of the JVM. See {@link Camunda7HistoryCleanup}.
 */
public class Camunda7HistoryCleanupProperties {

  /**
   * Starts with nothing set, which means no cleanup.
   */
  public Camunda7HistoryCleanupProperties() {

  }

  /** The time of day the cleanup starts at. */
  private String windowStart;

  /** The time of day the cleanup stops at. */
  private String windowEnd;

  /** How many jobs share the work. */
  private Integer degreeOfParallelism;

  /**
   * The time of day the cleanup starts at.
   *
   * @return The time as it was written, <code>null</code> where it is not set
   */
  public String getWindowStart() {
    return windowStart;
  }

  /**
   * The time of day the cleanup starts at.
   *
   * @param windowStart A time as <code>HH:mm</code>
   */
  public void setWindowStart(
      final String windowStart) {
    this.windowStart = windowStart;
  }

  /**
   * The time of day the cleanup stops at.
   *
   * @return The time as it was written, <code>null</code> where it is not set
   */
  public String getWindowEnd() {
    return windowEnd;
  }

  /**
   * The time of day the cleanup stops at.
   *
   * @param windowEnd A time as <code>HH:mm</code>
   */
  public void setWindowEnd(
      final String windowEnd) {
    this.windowEnd = windowEnd;
  }

  /**
   * How many jobs share the work.
   *
   * @return The number, <code>null</code> where it is not set
   */
  public Integer getDegreeOfParallelism() {
    return degreeOfParallelism;
  }

  /**
   * How many jobs share the work.
   *
   * @param degreeOfParallelism A number from 1 to 8
   */
  public void setDegreeOfParallelism(
      final Integer degreeOfParallelism) {
    this.degreeOfParallelism = degreeOfParallelism;
  }

}
