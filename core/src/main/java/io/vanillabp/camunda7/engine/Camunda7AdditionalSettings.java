package io.vanillabp.camunda7.engine;

import java.beans.IntrospectionException;
import java.beans.Introspector;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.function.Function;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.jobexecutor.JobExecutor;

/**
 * The values of the {@link Camunda7AdditionalKeys} for one adapter id, and the steps both
 * platforms take with them: find the implementations, read the values, check them and hand them
 * to the engine.
 * <p>
 * A platform reads each declared key as text and gives this class a function from the full name
 * of a key to its text. So the values are parsed here, once for both platforms, and a wrong value
 * gets the same message on Spring Boot and on Quarkus. A text which is empty or blank counts as
 * not set, because Quarkus does not tell an empty value from a missing one.
 */
public final class Camunda7AdditionalSettings {

  private final String adapterId;

  private final List<Camunda7AdditionalKeys> implementations;

  /** The declared keys by name, in the order they were declared. */
  private final Map<String, Camunda7AdditionalKey> keys;

  /** The text of each declared key which is set. */
  private final Map<String, String> texts;

  private Camunda7AdditionalSettings(
      final String adapterId,
      final List<Camunda7AdditionalKeys> implementations,
      final Map<String, String> texts) {

    this.adapterId = adapterId;
    this.implementations = List.copyOf(implementations);
    this.keys = keysOf(implementations);
    this.texts = Map.copyOf(texts);

  }

  /**
   * Finds every implementation the class loader names in
   * <code>META-INF/services/io.vanillabp.camunda7.engine.Camunda7AdditionalKeys</code>, sorted by
   * class name so that every start reads them in the same order.
   *
   * @param classLoader The class loader of the application
   * @return The implementations, empty where there are none
   * @throws IllegalStateException If two implementations declare the same key, or an
   *           implementation declares a key the adapter reads itself
   */
  public static List<Camunda7AdditionalKeys> load(
      final ClassLoader classLoader) {

    final var implementations = new ArrayList<Camunda7AdditionalKeys>();
    ServiceLoader
        .load(Camunda7AdditionalKeys.class, classLoader)
        .forEach(implementations::add);
    implementations.sort(Comparator.comparing(implementation -> implementation
        .getClass()
        .getName()));
    keysOf(implementations);
    return List.copyOf(implementations);

  }

  /**
   * The names of every key the implementations declare, below
   * <code>vanillabp.adapters.&lt;id&gt;.</code>.
   *
   * @param implementations What {@link #load} found
   * @return The names, in the order they were declared
   */
  public static Set<String> namesOf(
      final List<Camunda7AdditionalKeys> implementations) {

    return keysOf(implementations).keySet();

  }

  /**
   * The keys of the engine's Spring Boot starter which the declared keys replace, see
   * {@link Camunda7AdditionalKey#replacesStarterKey}.
   *
   * @param implementations What {@link #load} found
   * @return For each replaced key below <code>&lt;name&gt;.bpm.</code> the name of the key which
   *         replaces it, below <code>vanillabp.adapters.&lt;id&gt;.</code>
   */
  public static Map<String, String> replacedStarterKeysOf(
      final List<Camunda7AdditionalKeys> implementations) {

    keysOf(implementations);
    return replacedKeysOf(implementations, Camunda7AdditionalKey::replacedStarterKeys);

  }

  /**
   * The keys of the engine's Quarkus extension which the declared keys replace, see
   * {@link Camunda7AdditionalKey#replacesExtensionKey}.
   *
   * @param implementations What {@link #load} found
   * @return For each replaced key below <code>quarkus.&lt;name&gt;.</code> the name of the key
   *         which replaces it, below <code>vanillabp.adapters.&lt;id&gt;.</code>
   */
  public static Map<String, String> replacedExtensionKeysOf(
      final List<Camunda7AdditionalKeys> implementations) {

    keysOf(implementations);
    return replacedKeysOf(implementations, Camunda7AdditionalKey::replacedExtensionKeys);

  }

  /**
   * Reads the values of one adapter id.
   *
   * @param adapterId The adapter id whose engine is being built
   * @param implementations What {@link #load} found
   * @param textOfKey The text the configuration holds for a full key name such as
   *          <code>vanillabp.adapters.c7.job-executor.acquire-with-skip-locked</code>, empty
   *          where the key is not set
   * @return The values, not checked yet
   */
  public static Camunda7AdditionalSettings read(
      final String adapterId,
      final List<Camunda7AdditionalKeys> implementations,
      final Function<String, Optional<String>> textOfKey) {

    final var texts = new LinkedHashMap<String, String>();
    for (final var name : namesOf(implementations)) {
      textOfKey
          .apply(fullName(adapterId, name))
          .filter(text -> !text.isBlank())
          .ifPresent(text -> texts.put(name, text.trim()));
    }
    return new Camunda7AdditionalSettings(adapterId, implementations, texts);

  }

  /**
   * The settings of an application without any implementation.
   *
   * @param adapterId The adapter id whose engine is being built
   * @return Settings which have no keys, no problems and change nothing
   */
  public static Camunda7AdditionalSettings none(
      final String adapterId) {

    return new Camunda7AdditionalSettings(adapterId, List.of(), Map.of());

  }

  /**
   * The adapter id these values belong to.
   *
   * @return The adapter id
   */
  public String adapterId() {
    return adapterId;
  }

  /**
   * The full name of a key as a developer writes it, for a message.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return For example <code>vanillabp.adapters.c7.job-executor.acquire-with-skip-locked</code>
   */
  public String keyOf(
      final String name) {

    return fullName(adapterId, name);

  }

  /**
   * Whether the configuration sets a declared key.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return <code>true</code> if the key has a value
   */
  public boolean isSet(
      final String name) {

    keyNamed(name);
    return texts.containsKey(name);

  }

  /**
   * The value of a key declared with {@link Camunda7AdditionalKey#ofBoolean}.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return The value, empty where the key is not set
   */
  public Optional<Boolean> booleanOf(
      final String name) {

    return valueOf(name, Boolean.class);

  }

  /**
   * The value of a key declared with {@link Camunda7AdditionalKey#ofInteger}.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return The value, empty where the key is not set
   */
  public Optional<Integer> integerOf(
      final String name) {

    return valueOf(name, Integer.class);

  }

  /**
   * The value of a key declared with {@link Camunda7AdditionalKey#ofLong}.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return The value, empty where the key is not set
   */
  public Optional<Long> longOf(
      final String name) {

    return valueOf(name, Long.class);

  }

  /**
   * The text of a key declared with {@link Camunda7AdditionalKey#ofString}.
   *
   * @param name The name below <code>vanillabp.adapters.&lt;id&gt;.</code>
   * @return The text without blanks around it, empty where the key is not set
   */
  public Optional<String> textOf(
      final String name) {

    return valueOf(name, String.class);

  }

  /**
   * Every problem of the values: first each value which does not have its declared type, then
   * what the implementations find. An implementation is asked only if all its values have their
   * type, so it never has to deal with a value which does not parse.
   *
   * @return The problems, each one a sentence which names the key, empty if all is well
   */
  public List<String> problems() {

    final var problems = new ArrayList<String>();
    final var wrongTypes = new LinkedHashSet<String>();
    keys
        .values()
        .forEach(key -> typeProblemOf(key).ifPresent(problem -> {
          problems.add(problem);
          wrongTypes.add(key.name());
        }));
    for (final var implementation : implementations) {
      final var allParse = implementation
          .keys()
          .stream()
          .noneMatch(key -> wrongTypes.contains(key.name()));
      if (allParse) {
        implementation.validate(this, problems);
      }
    }
    return problems;

  }

  /**
   * Hands the values to the engine, one implementation after the other. Call it after
   * {@link #problems()} was empty.
   *
   * @param configuration The engine configuration, before the engine is built
   * @param jobExecutor The job executor the engine will use
   */
  public void applyTo(
      final ProcessEngineConfigurationImpl configuration,
      final JobExecutor jobExecutor) {

    implementations.forEach(implementation -> implementation.applyTo(this, configuration, jobExecutor));

  }

  private <T> Optional<T> valueOf(
      final String name,
      final Class<T> type) {

    final var key = keyNamed(name);
    if (key.type() != type) {
      throw new IllegalArgumentException("The additional key '%s' has the type %s, not %s."
          .formatted(name, key.type().getSimpleName(), type.getSimpleName()));
    }
    final var text = texts.get(name);
    if (text == null) {
      return Optional.empty();
    }
    if (typeProblemOf(key).isPresent()) {
      throw new IllegalStateException("'%s' was read before its value was checked, see problems()."
          .formatted(keyOf(name)));
    }
    return Optional.of(type.cast(parsed(key, text)));

  }

  private Camunda7AdditionalKey keyNamed(
      final String name) {

    final var key = keys.get(name);
    if (key == null) {
      throw new IllegalArgumentException("'%s' is no additional key. Declare it in keys() of its Camunda7AdditionalKeys."
          .formatted(name));
    }
    return key;

  }

  private Optional<String> typeProblemOf(
      final Camunda7AdditionalKey key) {

    final var text = texts.get(key.name());
    if (text == null) {
      return Optional.empty();
    }
    try {
      parsed(key, text);
      return Optional.empty();
    } catch (IllegalArgumentException e) {
      return Optional.of("'%s' is '%s'. %s".formatted(keyOf(key.name()), text, e.getMessage()));
    }

  }

  /**
   * Parses a text into the type of its key.
   *
   * @throws IllegalArgumentException With what to write instead, if the text does not parse
   */
  private static Object parsed(
      final Camunda7AdditionalKey key,
      final String text) {

    if (key.type() == Boolean.class) {
      // stricter than both platforms on purpose: Quarkus reads 'yes', 'on' and 'y' as true,
      // and Spring Boot does not know 'y'. One rule for both is only 'true' and 'false'
      if ("true".equalsIgnoreCase(text)) {
        return Boolean.TRUE;
      }
      if ("false".equalsIgnoreCase(text)) {
        return Boolean.FALSE;
      }
      throw new IllegalArgumentException("Write true or false.");
    }
    if (key.type() == Integer.class) {
      try {
        return Integer.valueOf(text);
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("Write a whole number between %d and %d."
            .formatted(Integer.MIN_VALUE, Integer.MAX_VALUE), e);
      }
    }
    if (key.type() == Long.class) {
      try {
        return Long.valueOf(text);
      } catch (NumberFormatException e) {
        throw new IllegalArgumentException("Write a whole number between %d and %d."
            .formatted(Long.MIN_VALUE, Long.MAX_VALUE), e);
      }
    }
    return text;

  }

  private static String fullName(
      final String adapterId,
      final String name) {

    return "vanillabp.adapters.%s.%s".formatted(adapterId, name);

  }

  private static Map<String, String> replacedKeysOf(
      final Collection<Camunda7AdditionalKeys> implementations,
      final Function<Camunda7AdditionalKey, List<String>> replacedKeys) {

    final var result = new LinkedHashMap<String, String>();
    implementations
        .stream()
        .flatMap(implementation -> implementation
            .keys()
            .stream())
        .forEach(key -> replacedKeys
            .apply(key)
            .forEach(replaced -> result.put(replaced, key.name())));
    return Map.copyOf(result);

  }

  /**
   * Ends with a message where two declared keys replace the same old key. The old key is compared
   * without its dashes, because both platforms bind <code>acquire-by-priority</code> and
   * <code>acquireByPriority</code> as the same key.
   *
   * @param kind What the old keys are, for the message
   * @param replacedBy The declared key which replaces each old key so far, by the old key without
   *          dashes
   * @param replacedKeys The old keys one declared key replaces
   * @param name The name of that declared key
   * @param className The class which declares it
   */
  private static void refuseTwoReplacementsOfOneKey(
      final String kind,
      final Map<String, String> replacedBy,
      final List<String> replacedKeys,
      final String name,
      final String className) {

    for (final var replaced : replacedKeys) {
      final var earlier = replacedBy.putIfAbsent(replaced.replace("-", ""), "'%s' of %s".formatted(name, className));
      if (earlier != null) {
        throw new IllegalStateException("The %s '%s' is replaced by %s and by '%s' of %s. Let only one of them replace it."
            .formatted(kind, replaced, earlier, name, className));
      }
    }

  }

  /**
   * The declared keys by name.
   *
   * @throws IllegalStateException If two implementations declare the same key, one declares a
   *           key the adapter reads itself, or two keys replace the same old key
   */
  private static Map<String, Camunda7AdditionalKey> keysOf(
      final Collection<Camunda7AdditionalKeys> implementations) {

    final var result = new LinkedHashMap<String, Camunda7AdditionalKey>();
    final var declaredBy = new LinkedHashMap<String, String>();
    final var starterKeyReplacedBy = new LinkedHashMap<String, String>();
    final var extensionKeyReplacedBy = new LinkedHashMap<String, String>();
    final var keysOfTheAdapter = keysOfTheAdapter();
    for (final var implementation : implementations) {
      final var className = implementation
          .getClass()
          .getName();
      for (final var key : implementation.keys()) {
        final var earlier = declaredBy.putIfAbsent(key.name(), className);
        if (earlier != null) {
          throw new IllegalStateException("The additional key '%s' is declared by %s and by %s. Keep one of them."
              .formatted(key.name(), earlier, className));
        }
        if (keysOfTheAdapter.stream().anyMatch(own -> key.name().equals(own) || key.name().startsWith(own
            + "."))) {
          throw new IllegalStateException(
              "The additional key '%s' of %s is a key the adapter reads itself. Give it a name of its own."
                  .formatted(key.name(), className));
        }
        refuseTwoReplacementsOfOneKey("starter key", starterKeyReplacedBy, key.replacedStarterKeys(), key.name(),
            className);
        refuseTwoReplacementsOfOneKey("Quarkus extension key", extensionKeyReplacedBy, key.replacedExtensionKeys(),
            key.name(), className);
        result.put(key.name(), key);
      }
    }
    return result;

  }

  /**
   * The keys of {@link Camunda7EngineProperties} and of the sections below it, with dashes, as
   * the platforms bind them. A section such as <code>job-executor</code> itself is not in the
   * set, because additional keys belong into it.
   */
  private static Set<String> keysOfTheAdapter() {

    final var result = new LinkedHashSet<String>();
    addKeysOf("", Camunda7EngineProperties.class, result);
    return result;

  }

  private static void addKeysOf(
      final String prefix,
      final Class<?> type,
      final Set<String> keys) {

    try {
      for (final var property : Introspector
          .getBeanInfo(type, Object.class)
          .getPropertyDescriptors()) {
        if ((property.getReadMethod() == null) || (property.getWriteMethod() == null)) {
          continue;
        }
        final var name = prefix + dashed(property.getName());
        final var propertyType = property.getPropertyType();
        if (!propertyType.isEnum() && propertyType
            .getPackageName()
            .startsWith("io.vanillabp")) {
          addKeysOf(name
              + ".", propertyType, keys);
        } else {
          keys.add(name);
        }
      }
    } catch (IntrospectionException e) {
      throw new IllegalStateException("Cannot read the keys of %s".formatted(type.getName()), e);
    }

  }

  private static String dashed(
      final String camelCase) {

    final var result = new StringBuilder();
    for (final var character : camelCase.toCharArray()) {
      if (Character.isUpperCase(character)) {
        result
            .append('-')
            .append(Character.toLowerCase(character));
      } else {
        result.append(character);
      }
    }
    return result.toString();

  }

}
