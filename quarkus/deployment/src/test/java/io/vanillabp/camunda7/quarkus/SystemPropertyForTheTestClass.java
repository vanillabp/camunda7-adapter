package io.vanillabp.camunda7.quarkus;

import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;

/**
 * Sets a system property for the classes of one test class and takes it out again afterwards.
 * Register it before the {@code QuarkusExtensionTest}, with a lower {@code @Order}, so that the
 * property is there when Quarkus builds its configuration.
 * <p>
 * A property set in a <code>static</code> block would stay for every test class which the JVM
 * loads after it. JUnit may load a class before it runs it, so the property can even reach a
 * class which runs earlier.
 */
public final class SystemPropertyForTheTestClass implements BeforeAllCallback, AfterAllCallback {

  private final String name;

  private final String value;

  private String valueBefore;

  /**
   * @param name The name of the system property
   * @param value Its value while the test class runs
   */
  public SystemPropertyForTheTestClass(
      final String name,
      final String value) {

    this.name = name;
    this.value = value;

  }

  @Override
  public void beforeAll(
      final ExtensionContext context) {

    valueBefore = System.getProperty(name);
    System.setProperty(name, value);

  }

  @Override
  public void afterAll(
      final ExtensionContext context) {

    if (valueBefore == null) {
      System.clearProperty(name);
    } else {
      System.setProperty(name, valueBefore);
    }

  }

}
