package io.vanillabp.camunda7.engine;

/**
 * The settings of an engine's job executor, below
 * <code>vanillabp.adapters.&lt;id&gt;.job-executor.*</code>. They belong to the whole engine, so
 * they exist only at the adapter level, not per workflow module, workflow or task.
 * <p>
 * Every default is what the adapter did before these keys existed. For the acquisition and the
 * order of jobs that is the engine's own default. For the thread pool it is what each platform
 * builds: a core of 3 threads, a maximum of 10 and a queue of 3 jobs, as Camunda's Spring Boot
 * starter of version 1 did. {@code Camunda7JobExecutorSettingsTest} holds the defaults against
 * the engine.
 * <p>
 * {@link Camunda7JobExecutorSettings} checks the values and hands them to the engine. See
 * decision 71 in the repository's DECISIONS.md for which of them meet the due-date sleep and
 * why that is fine.
 * <p>
 * Times are ISO-8601 durations such as <code>PT5M</code>, as every other duration of VanillaBP.
 * They are kept as the text the developer wrote, because both platforms would read a bare number
 * as a duration without saying so: Spring Boot as milliseconds, Quarkus as seconds.
 * {@link Camunda7JobExecutorSettings#validate} reads the text and refuses a bare number.
 */
public class Camunda7JobExecutorProperties {

  /**
   * The platform integration builds one per adapter id and fills it through the setters. So a
   * key which a deployment does not set keeps the default written next to it.
   */
  public Camunda7JobExecutorProperties() {

  }

  /** The threads the pool keeps even when they have nothing to do. */
  private int corePoolSize = 3;

  /** The most threads the pool runs at once. */
  private int maxPoolSize = 10;

  /** How many acquired jobs wait for a free thread. */
  private int queueCapacity = 3;

  /** How many jobs one acquisition cycle fetches from one engine. */
  private int maxJobsPerAcquisition = 3;

  /** How long a node holds the lock of a job it fetched. */
  private String lockTime = "PT5M";

  /** How long an idle job executor waits before it polls again, at first. */
  private String waitTime = "PT5S";

  /** The longest wait of an idle job executor between two polls. */
  private String maxWait = "PT1M";

  /** By how much the wait grows from one idle cycle to the next. The backoff grows the same. */
  private float waitIncreaseFactor = 2;

  /** How long the job executor waits after it lost a job to the lock of another node, at first. */
  private String backoffTime = "PT0S";

  /** The longest wait after lost locks. */
  private String maxBackoff = "PT0S";

  /** After how many cycles without a lost lock the backoff gets shorter again. */
  private int backoffDecreaseThreshold = 100;

  /** Whether jobs with a higher priority are fetched first. */
  private boolean acquireByPriority = false;

  /** Whether timer jobs are fetched before other jobs. */
  private boolean preferTimerJobs = false;

  /** The lowest priority this engine fetches, <code>null</code> for no bound. */
  private Long priorityRangeMin;

  /** The highest priority this engine fetches, <code>null</code> for no bound. */
  private Long priorityRangeMax;

  /**
   * The threads the pool keeps even when they have nothing to do.
   *
   * @return The configured number, 3 unless a deployment says otherwise
   */
  public int getCorePoolSize() {
    return corePoolSize;
  }

  /**
   * The threads the pool keeps even when they have nothing to do.
   *
   * @param corePoolSize At least 1, and not more than {@code max-pool-size}
   */
  public void setCorePoolSize(
      final int corePoolSize) {
    this.corePoolSize = corePoolSize;
  }

  /**
   * The most threads the pool runs at once.
   *
   * @return The configured number, 10 unless a deployment says otherwise
   */
  public int getMaxPoolSize() {
    return maxPoolSize;
  }

  /**
   * The most threads the pool runs at once.
   *
   * @param maxPoolSize At least {@code core-pool-size}
   */
  public void setMaxPoolSize(
      final int maxPoolSize) {
    this.maxPoolSize = maxPoolSize;
  }

  /**
   * How many acquired jobs wait for a free thread.
   *
   * @return The configured number, 3 unless a deployment says otherwise
   */
  public int getQueueCapacity() {
    return queueCapacity;
  }

  /**
   * How many acquired jobs wait for a free thread.
   *
   * @param queueCapacity At least 1
   */
  public void setQueueCapacity(
      final int queueCapacity) {
    this.queueCapacity = queueCapacity;
  }

  /**
   * How many jobs one acquisition cycle fetches from one engine.
   *
   * @return The configured number, 3 unless a deployment says otherwise
   */
  public int getMaxJobsPerAcquisition() {
    return maxJobsPerAcquisition;
  }

  /**
   * How many jobs one acquisition cycle fetches from one engine.
   *
   * @param maxJobsPerAcquisition At least 1
   */
  public void setMaxJobsPerAcquisition(
      final int maxJobsPerAcquisition) {
    this.maxJobsPerAcquisition = maxJobsPerAcquisition;
  }

  /**
   * How long a node holds the lock of a job it fetched.
   *
   * @return The ISO-8601 duration as written, <code>PT5M</code> unless a deployment says
   *         otherwise
   */
  public String getLockTime() {
    return lockTime;
  }

  /**
   * How long a node holds the lock of a job it fetched.
   *
   * @param lockTime An ISO-8601 duration, at least one millisecond
   */
  public void setLockTime(
      final String lockTime) {
    this.lockTime = lockTime;
  }

  /**
   * How long an idle job executor waits before it polls again, at first.
   *
   * @return The ISO-8601 duration as written, <code>PT5S</code> unless a deployment says
   *         otherwise
   */
  public String getWaitTime() {
    return waitTime;
  }

  /**
   * How long an idle job executor waits before it polls again, at first.
   *
   * @param waitTime An ISO-8601 duration, at least one millisecond
   */
  public void setWaitTime(
      final String waitTime) {
    this.waitTime = waitTime;
  }

  /**
   * The longest wait of an idle job executor between two polls.
   *
   * @return The ISO-8601 duration as written, <code>PT1M</code> unless a deployment says
   *         otherwise
   */
  public String getMaxWait() {
    return maxWait;
  }

  /**
   * The longest wait of an idle job executor between two polls.
   *
   * @param maxWait An ISO-8601 duration, at least {@code wait-time}
   */
  public void setMaxWait(
      final String maxWait) {
    this.maxWait = maxWait;
  }

  /**
   * By how much the wait and the backoff grow from one cycle to the next.
   *
   * @return The configured factor, 2 unless a deployment says otherwise
   */
  public float getWaitIncreaseFactor() {
    return waitIncreaseFactor;
  }

  /**
   * By how much the wait and the backoff grow from one cycle to the next.
   *
   * @param waitIncreaseFactor More than 1
   */
  public void setWaitIncreaseFactor(
      final float waitIncreaseFactor) {
    this.waitIncreaseFactor = waitIncreaseFactor;
  }

  /**
   * How long the job executor waits after it lost a job to the lock of another node, at
   * first.
   *
   * @return The ISO-8601 duration as written, <code>PT0S</code> unless a deployment says
   *         otherwise
   */
  public String getBackoffTime() {
    return backoffTime;
  }

  /**
   * How long the job executor waits after it lost a job to the lock of another node, at
   * first.
   *
   * @param backoffTime An ISO-8601 duration, zero for no backoff
   */
  public void setBackoffTime(
      final String backoffTime) {
    this.backoffTime = backoffTime;
  }

  /**
   * The longest wait after lost locks.
   *
   * @return The ISO-8601 duration as written, <code>PT0S</code> unless a deployment says
   *         otherwise
   */
  public String getMaxBackoff() {
    return maxBackoff;
  }

  /**
   * The longest wait after lost locks.
   *
   * @param maxBackoff An ISO-8601 duration, zero or more, and at least {@code backoff-time} where that
   *          is set
   */
  public void setMaxBackoff(
      final String maxBackoff) {
    this.maxBackoff = maxBackoff;
  }

  /**
   * After how many cycles without a lost lock the backoff gets shorter again.
   *
   * @return The configured number, 100 unless a deployment says otherwise
   */
  public int getBackoffDecreaseThreshold() {
    return backoffDecreaseThreshold;
  }

  /**
   * After how many cycles without a lost lock the backoff gets shorter again.
   *
   * @param backoffDecreaseThreshold 0 or more
   */
  public void setBackoffDecreaseThreshold(
      final int backoffDecreaseThreshold) {
    this.backoffDecreaseThreshold = backoffDecreaseThreshold;
  }

  /**
   * Whether jobs with a higher priority are fetched first.
   *
   * @return The configured answer, <code>false</code> unless a deployment says otherwise
   */
  public boolean isAcquireByPriority() {
    return acquireByPriority;
  }

  /**
   * Whether jobs with a higher priority are fetched first.
   *
   * @param acquireByPriority The answer
   */
  public void setAcquireByPriority(
      final boolean acquireByPriority) {
    this.acquireByPriority = acquireByPriority;
  }

  /**
   * Whether timer jobs are fetched before other jobs.
   *
   * @return The configured answer, <code>false</code> unless a deployment says otherwise
   */
  public boolean isPreferTimerJobs() {
    return preferTimerJobs;
  }

  /**
   * Whether timer jobs are fetched before other jobs.
   *
   * @param preferTimerJobs The answer
   */
  public void setPreferTimerJobs(
      final boolean preferTimerJobs) {
    this.preferTimerJobs = preferTimerJobs;
  }

  /**
   * The lowest priority this engine fetches. The engine reads it only together with
   * {@code acquire-by-priority}.
   *
   * @return The configured priority, <code>null</code> for no lower bound
   */
  public Long getPriorityRangeMin() {
    return priorityRangeMin;
  }

  /**
   * The lowest priority this engine fetches.
   *
   * @param priorityRangeMin Not more than {@code priority-range-max}
   */
  public void setPriorityRangeMin(
      final Long priorityRangeMin) {
    this.priorityRangeMin = priorityRangeMin;
  }

  /**
   * The highest priority this engine fetches. The engine reads it only together with
   * {@code acquire-by-priority}.
   *
   * @return The configured priority, <code>null</code> for no upper bound
   */
  public Long getPriorityRangeMax() {
    return priorityRangeMax;
  }

  /**
   * The highest priority this engine fetches.
   *
   * @param priorityRangeMax Not less than {@code priority-range-min}
   */
  public void setPriorityRangeMax(
      final Long priorityRangeMax) {
    this.priorityRangeMax = priorityRangeMax;
  }

}
