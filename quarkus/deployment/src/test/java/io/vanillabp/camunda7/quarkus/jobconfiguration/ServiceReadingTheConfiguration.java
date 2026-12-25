package io.vanillabp.camunda7.quarkus.jobconfiguration;

import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

/**
 * A service of the application with configuration of its own. Quarkus creates it at the first
 * call. In the test that call comes from a workflow task, so from a thread of the engine's job
 * executor.
 */
@ApplicationScoped
public class ServiceReadingTheConfiguration {

  @Inject
  LimitsOfTheModule limits;

  public int highestScore() {

    return limits.score();

  }

}
