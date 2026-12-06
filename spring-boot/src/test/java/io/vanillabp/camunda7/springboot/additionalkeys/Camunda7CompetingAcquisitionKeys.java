package io.vanillabp.camunda7.springboot.additionalkeys;

import java.util.List;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.jobexecutor.JobExecutor;

import io.vanillabp.camunda7.engine.Camunda7AdditionalKey;
import io.vanillabp.camunda7.engine.Camunda7AdditionalKeys;
import io.vanillabp.camunda7.engine.Camunda7AdditionalSettings;

/**
 * A second fork's key which replaces the same old keys as {@link Camunda7ExclusiveAcquisitionKeys}.
 * Its own name is different, so only the replaced keys collide. Next to that class it ends the
 * start.
 */
public final class Camunda7CompetingAcquisitionKeys implements Camunda7AdditionalKeys {

  /** The name of the key below <code>vanillabp.adapters.&lt;id&gt;.</code>. */
  public static final String COMPETING = "job-executor.competing-acquisition";

  /**
   * {@link java.util.ServiceLoader} builds the class through this constructor.
   */
  public Camunda7CompetingAcquisitionKeys() {

  }

  @Override
  public List<Camunda7AdditionalKey> keys() {

    return List
        .of(Camunda7AdditionalKey
            .ofBoolean(COMPETING)
            .replacesStarterKey(Camunda7ExclusiveAcquisitionKeys.REPLACED_STARTER_KEY)
            .replacesExtensionKey(Camunda7ExclusiveAcquisitionKeys.REPLACED_EXTENSION_KEY));

  }

  @Override
  public void applyTo(
      final Camunda7AdditionalSettings settings,
      final ProcessEngineConfigurationImpl configuration,
      final JobExecutor jobExecutor) {

  }

}
