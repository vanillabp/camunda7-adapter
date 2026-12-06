package io.vanillabp.camunda7.springboot.engine;

import java.util.Optional;

import org.springframework.boot.context.properties.ConfigurationPropertiesBindHandlerAdvisor;
import org.springframework.boot.context.properties.bind.BindHandler;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.context.ApplicationContext;

import io.vanillabp.camunda7.engine.Camunda7AdditionalKeys;
import io.vanillabp.camunda7.engine.Camunda7AdditionalSettings;

/**
 * Reads the {@link Camunda7AdditionalKeys} of one adapter id on Spring Boot.
 * <p>
 * The platform ends the start for every key below <code>vanillabp</code> which no binding took
 * over. It writes down what was taken over with a bind handler, which every
 * {@code @ConfigurationProperties} class gets through a
 * {@link ConfigurationPropertiesBindHandlerAdvisor}. An additional key has no such class, because
 * its name is known only at runtime. So each declared key is bound here by itself, with the bind
 * handlers of every advisor of the application. The platform then counts exactly the declared keys
 * as read, and a key next to them which nobody declares still ends the start.
 * <p>
 * Each key is bound as text. {@link Camunda7AdditionalSettings} parses it, so a wrong value gets
 * the same message as on Quarkus.
 */
final class Camunda7SpringAdditionalKeys {

  private Camunda7SpringAdditionalKeys() {
  }

  /**
   * Finds the implementations through the class loader of the application and binds their keys
   * for one adapter id.
   *
   * @param adapterId The adapter id whose engine is being built
   * @param applicationContext The context the engine is built in
   * @return The values, not checked yet
   */
  static Camunda7AdditionalSettings read(
      final String adapterId,
      final ApplicationContext applicationContext) {

    final var classLoader = applicationContext.getClassLoader() != null
        ? applicationContext.getClassLoader()
        : Camunda7SpringAdditionalKeys.class.getClassLoader();
    final var implementations = Camunda7AdditionalSettings.load(classLoader);
    if (implementations.isEmpty()) {
      return Camunda7AdditionalSettings.none(adapterId);
    }

    var bindHandler = BindHandler.DEFAULT;
    for (final var advisor : applicationContext
        .getBeanProvider(ConfigurationPropertiesBindHandlerAdvisor.class)
        .orderedStream()
        .toList()) {
      bindHandler = advisor.apply(bindHandler);
    }
    final var handler = bindHandler;
    final var binder = Binder.get(applicationContext.getEnvironment());
    return Camunda7AdditionalSettings
        .read(adapterId, implementations, key -> Optional
            .ofNullable(binder
                .bind(nameOf(adapterId, key), Bindable.of(String.class), handler)
                .orElse(null)));

  }

  /**
   * The name to bind. The adapter id goes into brackets, because it may hold a dot or capitals,
   * and Spring Boot finds a key written without the brackets under this name as well.
   */
  private static ConfigurationPropertyName nameOf(
      final String adapterId,
      final String fullKey) {

    final var prefix = "vanillabp.adapters.%s.".formatted(adapterId);
    return ConfigurationPropertyName.of("vanillabp.adapters[%s].%s".formatted(adapterId, fullKey
        .substring(prefix.length())));

  }

}
