package io.vanillabp.camunda7.springboot.additionalkeys;

import java.util.List;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.jobexecutor.JobExecutor;

import io.vanillabp.camunda7.engine.Camunda7AdditionalKey;
import io.vanillabp.camunda7.engine.Camunda7AdditionalKeys;
import io.vanillabp.camunda7.engine.Camunda7AdditionalSettings;

/**
 * A key the way a fork adds one: a switch of the job executor which the engine has and the adapter
 * does not offer. It has the shape of Operaton's <code>acquire-with-skip-locked</code>, a boolean
 * which defaults to <code>false</code> and is handed to a setter of the engine configuration.
 */
public final class Camunda7ExclusiveAcquisitionKeys implements Camunda7AdditionalKeys {

  public static final String ACQUIRE_EXCLUSIVE = "job-executor.acquire-exclusive-over-process-hierarchies";

  /**
   * {@link java.util.ServiceLoader} builds the class through this constructor.
   */
  public Camunda7ExclusiveAcquisitionKeys() {

  }

  @Override
  public List<Camunda7AdditionalKey> keys() {

    return List.of(Camunda7AdditionalKey.ofBoolean(ACQUIRE_EXCLUSIVE));

  }

  @Override
  public void applyTo(
      final Camunda7AdditionalSettings settings,
      final ProcessEngineConfigurationImpl configuration,
      final JobExecutor jobExecutor) {

    configuration.setJobExecutorAcquireExclusiveOverProcessHierarchies(settings
        .booleanOf(ACQUIRE_EXCLUSIVE)
        .orElse(false));

  }

}
