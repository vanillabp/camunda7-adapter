package io.vanillabp.camunda7.engine;

/**
 * The settings of an engine's job executor, below
 * <code>vanillabp.adapters.&lt;id&gt;.job-executor.*</code>. They belong to the whole engine, so
 * they exist only at the adapter level, not per workflow module, workflow or task.
 * <p>
 * Every default is what the adapter did before these keys existed. For the acquisition and the
 * order of jobs that is the engine's own default. For the thread pool it is what each platform
 * builds: a core of 3 threads and a maximum of 10 on both, and a queue of 10 jobs on Spring Boot
 * or 3 on Quarkus. {@code Camunda7JobExecutorSettingsTest} holds the defaults against the
 * engine.
 * <p>
 * {@link Camunda7JobExecutorSettings} checks the values and hands them to the engine. See
 * decision 71 in the repository's DECISIONS.md for which of them meet the due-date sleep and
 * why that is fine.
 * <p>
 * Times are numbers of milliseconds, as in the engine and in the keys of version 1.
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

  /**
   * How many acquired jobs wait for a free thread. <code>null</code> keeps what the platform
   * builds: 10 on Spring Boot, 3 on Quarkus.
   */
  private Integer queueCapacity;

  /** How many jobs one acquisition cycle fetches from one engine. */
  private int maxJobsPerAcquisition = 3;

  /** How long a node holds the lock of a job it fetched. */
  private int lockTime = 5 * 60 * 1000;

  /** How long an idle job executor waits before it polls again, at first. */
  private int waitTime = 5 * 1000;

  /** The longest wait of an idle job executor between two polls. */
  private long maxWait = 60 * 1000;

  /** By how much the wait grows from one idle cycle to the next. The backoff grows the same. */
  private float waitIncreaseFactor = 2;

  /** How long the job executor waits after it lost a job to the lock of another node, at first. */
  private int backoffTime = 0;

  /** The longest wait after lost locks. */
  private long maxBackoff = 0;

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
   * @return The configured number, <code>null</code> for what the platform builds
   */
  public Integer getQueueCapacity() {
    return queueCapacity;
  }

  /**
   * How many acquired jobs wait for a free thread.
   *
   * @param queueCapacity At least 1, <code>null</code> for what the platform builds
   */
  public void setQueueCapacity(
      final Integer queueCapacity) {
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
   * How long a node holds the lock of a job it fetched, in milliseconds.
   *
   * @return The configured time, 300000 unless a deployment says otherwise
   */
  public int getLockTime() {
    return lockTime;
  }

  /**
   * How long a node holds the lock of a job it fetched.
   *
   * @param lockTime At least 1 millisecond
   */
  public void setLockTime(
      final int lockTime) {
    this.lockTime = lockTime;
  }

  /**
   * How long an idle job executor waits before it polls again, at first, in milliseconds.
   *
   * @return The configured time, 5000 unless a deployment says otherwise
   */
  public int getWaitTime() {
    return waitTime;
  }

  /**
   * How long an idle job executor waits before it polls again, at first.
   *
   * @param waitTime At least 1 millisecond
   */
  public void setWaitTime(
      final int waitTime) {
    this.waitTime = waitTime;
  }

  /**
   * The longest wait of an idle job executor between two polls, in milliseconds.
   *
   * @return The configured time, 60000 unless a deployment says otherwise
   */
  public long getMaxWait() {
    return maxWait;
  }

  /**
   * The longest wait of an idle job executor between two polls.
   *
   * @param maxWait At least {@code wait-time}
   */
  public void setMaxWait(
      final long maxWait) {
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
   * How long the job executor waits after it lost a job to the lock of another node, at first,
   * in milliseconds.
   *
   * @return The configured time, 0 (no backoff) unless a deployment says otherwise
   */
  public int getBackoffTime() {
    return backoffTime;
  }

  /**
   * How long the job executor waits after it lost a job to the lock of another node, at first.
   *
   * @param backoffTime 0 or more milliseconds
   */
  public void setBackoffTime(
      final int backoffTime) {
    this.backoffTime = backoffTime;
  }

  /**
   * The longest wait after lost locks, in milliseconds.
   *
   * @return The configured time, 0 unless a deployment says otherwise
   */
  public long getMaxBackoff() {
    return maxBackoff;
  }

  /**
   * The longest wait after lost locks.
   *
   * @param maxBackoff 0 or more milliseconds, and at least {@code backoff-time} where that is set
   */
  public void setMaxBackoff(
      final long maxBackoff) {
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
