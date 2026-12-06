package io.vanillabp.camunda7.engine;

import java.util.Set;
import java.util.regex.Pattern;

/**
 * One key of a {@link Camunda7AdditionalKeys} implementation: its name below
 * <code>vanillabp.adapters.&lt;id&gt;.</code> and the type of its value.
 * <p>
 * The type is one of {@link Boolean}, {@link Integer}, {@link Long} and {@link String}. Both
 * platforms read the value as text, and {@link Camunda7AdditionalSettings} parses it, so a wrong
 * value gets the same message on Spring Boot and on Quarkus. A duration is a {@link String} whose
 * implementation parses it, as the job executor keys of the adapter do.
 *
 * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>, in lower case with
 *          dashes, for example <code>job-executor.acquire-with-skip-locked</code>
 * @param type The type of the value
 */
public record Camunda7AdditionalKey(
                                    String name,
                                    Class<?> type) {

  private static final Set<Class<?>> TYPES = Set.of(Boolean.class, Integer.class, Long.class, String.class);

  /** Steps in lower case with dashes, separated by dots. */
  private static final Pattern NAME = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*(\\.[a-z0-9]+(-[a-z0-9]+)*)*");

  /**
   * Checks the name and the type at once, so a mistake in a fork shows up the first time the
   * class is used and not at some later start.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @param type The type of the value
   * @throws IllegalArgumentException If the name is not written in lower case with dashes, or the
   *           type is not one of the four
   */
  public Camunda7AdditionalKey {

    if ((name == null) || !NAME.matcher(name).matches()) {
      throw new IllegalArgumentException(
          "The name of an additional key is '%s'. Write it in lower case with dashes, below 'vanillabp.adapters.<id>.', such as 'job-executor.acquire-with-skip-locked'."
              .formatted(name));
    }
    if (!TYPES.contains(type)) {
      throw new IllegalArgumentException(
          "The additional key '%s' has the type %s. Use Boolean, Integer, Long or String.".formatted(name, type));
    }

  }

  /**
   * A key which takes <code>true</code> or <code>false</code>.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return The key
   */
  public static Camunda7AdditionalKey ofBoolean(
      final String name) {

    return new Camunda7AdditionalKey(name, Boolean.class);

  }

  /**
   * A key which takes a whole number of type <code>int</code>.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return The key
   */
  public static Camunda7AdditionalKey ofInteger(
      final String name) {

    return new Camunda7AdditionalKey(name, Integer.class);

  }

  /**
   * A key which takes a whole number of type <code>long</code>.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return The key
   */
  public static Camunda7AdditionalKey ofLong(
      final String name) {

    return new Camunda7AdditionalKey(name, Long.class);

  }

  /**
   * A key which takes any text.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return The key
   */
  public static Camunda7AdditionalKey ofString(
      final String name) {

    return new Camunda7AdditionalKey(name, String.class);

  }

}
