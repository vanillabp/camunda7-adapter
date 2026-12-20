package io.vanillabp.camunda7.springboot.webapps;

import java.util.Map;

import org.camunda.bpm.spring.boot.starter.property.CamundaBpmProperties;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * Switches off Camunda 7's own engine auto-configuration, which arrives with the webapp
 * starter this module depends on.
 *
 * <p>
 * That auto-configuration always builds a {@code ProcessEngineFactoryBean}. So an
 * application would end up with two engines on one datasource. One is the engine VanillaBP
 * built and configured. The other is one the starter builds from its own keys.
 * Both would run a job executor, and the second one would take the jobs of the first. The
 * webapps themselves do not need it. They find engines through the
 * {@code RuntimeContainerDelegate}, and {@link Camunda7WebappsRegistration} registers
 * VanillaBP's engines there.
 * </p>
 *
 * <p>
 * The value is added as the LAST property source, so an application can still see and
 * override it. Setting it to <code>true</code> is a defect, not a choice. So the start
 * fails with a message which says why.
 * </p>
 */
public class Camunda7WebappsEnvironmentPostProcessor implements EnvironmentPostProcessor {

  /**
   * Spring Boot builds the class from <code>spring.factories</code>, before the context
   * exists.
   */
  public Camunda7WebappsEnvironmentPostProcessor() {

  }

  /**
   * The key which switches the starter's engine auto-configuration on or off, here
   * <code>camunda.bpm.enabled</code>. It is built from the prefix of the starter's own
   * properties class and not written as text. A fork of Camunda 7 renames that class, and its
   * starter reads the key under its own prefix.
   */
  static final String ENGINE_ENABLED_KEY = CamundaBpmProperties.PREFIX
      + ".enabled";

  /**
   * The adapter's check for keys of version 1 skips a source named
   * <code>vanillabp-&lt;adapter type&gt;-webapps</code>. So the default is no key the
   * application wrote, also for the adapter of a fork of Camunda 7 in the same application.
   */
  static final String PROPERTY_SOURCE_NAME = "vanillabp-camunda7-webapps";

  @Override
  public void postProcessEnvironment(
      final ConfigurableEnvironment environment,
      final SpringApplication application) {

    final var configured = environment.getProperty(ENGINE_ENABLED_KEY);

    if (Boolean.parseBoolean(configured)) {

      throw new IllegalStateException(
          """
              '%s' is set to true, but VanillaBP builds and owns the Camunda 7 engines. \
              Camunda 7's engine auto-configuration would add a second engine on the same \
              datasource, whose job executor would acquire the jobs of the first one. \
              Remove the property (the webapps do not need it) and configure the engine \
              at 'vanillabp.adapters.<id>.*' instead."""
              .formatted(ENGINE_ENABLED_KEY));

    }

    if (configured != null) {
      // explicitly disabled by the application - nothing to add
      return;
    }

    environment
        .getPropertySources()
        .addLast(new MapPropertySource(
            PROPERTY_SOURCE_NAME, Map.of(ENGINE_ENABLED_KEY, "false")));

  }

}
