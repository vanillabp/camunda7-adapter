package io.vanillabp.camunda7.quarkus.jobconfiguration;

import io.smallrye.config.ConfigMapping;
import io.smallrye.config.WithDefault;

/**
 * Configuration of an application, as a workflow module has it. No bean of the start reads it.
 */
@ConfigMapping(prefix = "limits-of-the-module")
public interface LimitsOfTheModule {

  /**
   * @return The one value of this configuration
   */
  @WithDefault("100")
  int score();

}
