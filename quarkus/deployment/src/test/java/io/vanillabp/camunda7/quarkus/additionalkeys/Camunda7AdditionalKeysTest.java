package io.vanillabp.camunda7.quarkus.additionalkeys;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.camunda7.quarkus.runtime.Camunda7QuarkusEngineRegistry;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import jakarta.inject.Inject;

/**
 * The value of a key a fork adds in files of its own reaches the engine on Quarkus, although the
 * mapping of the adapter does not know the key. The fork's class is
 * {@link Camunda7ExclusiveAcquisitionKeys}.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7AdditionalKeysTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> Camunda7AdditionalKeysApplication.archive("application"));

  @Inject
  Camunda7QuarkusEngineRegistry engineRegistry;

  @Test
  public void theValueReachesTheEngine() {

    final var configuration = (ProcessEngineConfigurationImpl) engineRegistry
        .engineFor("c7")
        .getProcessEngine()
        .getProcessEngineConfiguration();
    Assertions.assertTrue(configuration.isJobExecutorAcquireExclusiveOverProcessHierarchies());

  }

}
