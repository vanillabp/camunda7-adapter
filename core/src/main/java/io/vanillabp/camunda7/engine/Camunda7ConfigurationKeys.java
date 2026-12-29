package io.vanillabp.camunda7.engine;

import java.util.Collection;
import java.util.stream.Stream;

import io.vanillabp.camunda7.Camunda7Adapter;
import io.vanillabp.integration.adapter.spi.AdapterConfigurationKeys;

/**
 * Names the configuration keys this adapter reads below its adapter ids, for both platforms. The
 * platform ends the start for a key which stands below the id of another adapter type. It has to
 * know for that which type reads which key.
 * <p>
 * An application may run this adapter next to a fork of it, which reads the same keys for its own
 * type. Each of the two names its keys for itself.
 * <p>
 * A key which is missing here can end a start which is right, because the fork may name it. So a
 * test of each platform compares this list with everything the platform binds:
 * {@code EveryKeyIsNamedForThePlatformTest} in both of them. The keys of the web applications are not here. They
 * belong to a module of their own, which names them itself.
 */
public final class Camunda7ConfigurationKeys {

  /** One key per line. */
  private static final String[] AT_THE_ADAPTER = """
      database-schema-update
      history-time-to-live
      history-cleanup.window-start
      history-cleanup.window-end
      history-cleanup.degree-of-parallelism
      history-level
      id-generator
      data-source-name
      table-prefix
      serialization-format
      engine-plugins.*.plugin-class
      engine-plugins.*.properties.**
      tenant-id
      accept-unscoped-identifiers
      allow-listeners
      beans-in-expressions
      sleep-until-something-is-due
      db-metrics-reporting
      dmn-feel-legacy-behavior
      allow-plugins-to-change-adapter-settings
      job-executor.core-pool-size
      job-executor.max-pool-size
      job-executor.queue-capacity
      job-executor.max-jobs-per-acquisition
      job-executor.lock-time
      job-executor.wait-time
      job-executor.max-wait
      job-executor.wait-increase-factor
      job-executor.backoff-time
      job-executor.max-backoff
      job-executor.backoff-decrease-threshold
      job-executor.acquire-by-priority
      job-executor.prefer-timer-jobs
      job-executor.priority-range-min
      job-executor.priority-range-max
      """
      .lines()
      .toArray(String[]::new);

  /**
   * At a task both end the start, with a message of this adapter which says where they work. So
   * they are read there as well.
   */
  private static final String[] BELOW_THE_ADAPTER_LEVEL = {
      "serialization-format", "allow-listeners"
  };

  private Camunda7ConfigurationKeys() {
    // static helper
  }

  /**
   * The keys of this adapter, with the ones a fork adds in files of its own.
   *
   * @param additionalKeys The names of the additional keys, see
   *          {@link Camunda7AdditionalSettings#namesOf}. They are read in the section of the
   *          adapter only
   * @return The bean each platform publishes
   */
  public static AdapterConfigurationKeys with(
      final Collection<String> additionalKeys) {

    return AdapterConfigurationKeys
        .of(
            Camunda7Adapter.ADAPTER_TYPE,
            Stream
                .of(
                    AdapterConfigurationKeys.atTheAdapter(AT_THE_ADAPTER),
                    AdapterConfigurationKeys.atTheAdapter(additionalKeys.toArray(String[]::new)),
                    AdapterConfigurationKeys.atAWorkflowModule("tenant-id"),
                    AdapterConfigurationKeys.atAWorkflowModule(BELOW_THE_ADAPTER_LEVEL),
                    AdapterConfigurationKeys.atAWorkflow(BELOW_THE_ADAPTER_LEVEL),
                    AdapterConfigurationKeys.atATask(BELOW_THE_ADAPTER_LEVEL))
                .flatMap(Collection::stream)
                .toList());

  }

}
