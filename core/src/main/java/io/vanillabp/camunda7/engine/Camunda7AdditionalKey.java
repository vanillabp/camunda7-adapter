package io.vanillabp.camunda7.engine;

import java.util.ArrayList;
import java.util.List;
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
 * <p>
 * A key may name the keys it replaces: a key of Camunda's Spring Boot starter, which version 1
 * read, and a key of the engine's own Quarkus extension. Nothing in VanillaBP reads such an old
 * key, so the adapter ends the start where the configuration still has it. With
 * {@link #replacesStarterKey} and {@link #replacesExtensionKey} the message then names this key
 * instead of saying that nothing reads the old one. See decision 75 in the repository's
 * DECISIONS.md.
 *
 * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>, in lower case with
 *          dashes, for example <code>job-executor.acquire-with-skip-locked</code>
 * @param type The type of the value
 * @param replacedStarterKeys The keys of the engine's Spring Boot starter which this key replaces,
 *          each below <code>&lt;name&gt;.bpm.</code>, for example
 *          <code>job-executor-acquire-with-skip-locked</code>
 * @param replacedExtensionKeys The keys of the engine's Quarkus extension which this key replaces,
 *          each below <code>quarkus.&lt;name&gt;.</code>, for example
 *          <code>generic-config.job-executor-acquire-with-skip-locked</code>
 */
public record Camunda7AdditionalKey(
                                    String name,
                                    Class<?> type,
                                    List<String> replacedStarterKeys,
                                    List<String> replacedExtensionKeys) {

  private static final Set<Class<?>> TYPES = Set.of(Boolean.class, Integer.class, Long.class, String.class);

  /** Steps in lower case with dashes, separated by dots. */
  private static final Pattern NAME = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*(\\.[a-z0-9]+(-[a-z0-9]+)*)*");

  /** A starter key written with its prefix, such as <code>operaton.bpm.job-executor</code>. */
  private static final Pattern WITH_STARTER_PREFIX = Pattern.compile("[a-z0-9-]+\\.bpm\\..*");

  /**
   * Checks the names and the type at once, so a mistake in a fork shows up the first time the
   * class is used and not at some later start.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @param type The type of the value
   * @param replacedStarterKeys The keys of the engine's Spring Boot starter which this key
   *          replaces, below <code>&lt;name&gt;.bpm.</code>
   * @param replacedExtensionKeys The keys of the engine's Quarkus extension which this key
   *          replaces, below <code>quarkus.&lt;name&gt;.</code>
   * @throws IllegalArgumentException If a name is not written in lower case with dashes, a
   *           replaced key is written with its prefix, or the type is not one of the four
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
    replacedStarterKeys = replacedStarterKeys == null
        ? List.of()
        : List.copyOf(replacedStarterKeys);
    replacedExtensionKeys = replacedExtensionKeys == null
        ? List.of()
        : List.copyOf(replacedExtensionKeys);
    for (final var replaced : replacedStarterKeys) {
      if (!NAME.matcher(replaced).matches() || WITH_STARTER_PREFIX.matcher(replaced).matches()) {
        throw new IllegalArgumentException(
            "The additional key '%s' replaces the starter key '%s'. Write it below '<name>.bpm.', in lower case with dashes, such as 'job-executor-acquire-with-skip-locked'."
                .formatted(name, replaced));
      }
    }
    for (final var replaced : replacedExtensionKeys) {
      if (!NAME.matcher(replaced).matches() || replaced.startsWith("quarkus.")) {
        throw new IllegalArgumentException(
            "The additional key '%s' replaces the Quarkus extension key '%s'. Write it below 'quarkus.<name>.', in lower case with dashes, such as 'generic-config.job-executor-acquire-with-skip-locked'."
                .formatted(name, replaced));
      }
    }

  }

  /**
   * A key which replaces nothing.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @param type The type of the value
   */
  public Camunda7AdditionalKey(
      final String name,
      final Class<?> type) {

    this(name, type, List.of(), List.of());

  }

  /**
   * The same key, which also replaces a key of the engine's Spring Boot starter. Where the
   * configuration still has the old key, the start ends and the message says to write this key
   * instead. The old key is checked below the prefix of version 1, <code>camunda.bpm.</code>,
   * and below the prefix of the engine's own starter where it has another one, such as
   * <code>operaton.bpm.</code>.
   *
   * @param replaced The old key below <code>&lt;name&gt;.bpm.</code>, for example
   *          <code>job-executor-acquire-with-skip-locked</code>
   * @return A new key; this one stays as it is
   */
  public Camunda7AdditionalKey replacesStarterKey(
      final String replaced) {

    final var starterKeys = new ArrayList<>(replacedStarterKeys);
    starterKeys.add(replaced);
    return new Camunda7AdditionalKey(name, type, starterKeys, replacedExtensionKeys);

  }

  /**
   * The same key, which also replaces a key of the engine's Quarkus extension. Where the
   * configuration still has the old key, the start ends and the message says to write this key
   * instead.
   *
   * @param replaced The old key below <code>quarkus.&lt;name&gt;.</code>, for example
   *          <code>generic-config.job-executor-acquire-with-skip-locked</code>
   * @return A new key; this one stays as it is
   */
  public Camunda7AdditionalKey replacesExtensionKey(
      final String replaced) {

    final var extensionKeys = new ArrayList<>(replacedExtensionKeys);
    extensionKeys.add(replaced);
    return new Camunda7AdditionalKey(name, type, replacedStarterKeys, extensionKeys);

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
