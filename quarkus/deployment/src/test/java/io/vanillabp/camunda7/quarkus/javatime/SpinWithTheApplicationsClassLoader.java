package io.vanillabp.camunda7.quarkus.javatime;

import java.util.Map;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.spin.DataFormats;
import org.camunda.spin.plugin.impl.SpinProcessEnginePlugin;

/**
 * The SPIN plugin as <code>UPGRADE.md</code> shows it for Quarkus. It does what the plain
 * plugin does, with one difference: SPIN reads <code>META-INF/services</code> with the class
 * loader of the application, which loaded this class. The plain plugin uses the class loader
 * which loaded SPIN, and on Quarkus that one does not see the application in tests and in
 * dev mode.
 */
public class SpinWithTheApplicationsClassLoader extends SpinProcessEnginePlugin {

  @Override
  public void preInit(
      final ProcessEngineConfigurationImpl configuration) {

    DataFormats
        .loadDataFormats(
            getClass().getClassLoader(),
            Map.of(XXE_PROPERTY, isEnableXxeProcessing(), SP_PROPERTY, isEnableSecureXmlProcessing()));

  }

}
