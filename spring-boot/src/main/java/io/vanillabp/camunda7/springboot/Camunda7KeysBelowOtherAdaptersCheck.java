package io.vanillabp.camunda7.springboot;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.context.properties.ConfigurationPropertiesBean;
import org.springframework.boot.context.properties.source.ConfigurationPropertyName;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.IterableConfigurationPropertySource;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.core.ResolvableType;
import org.springframework.core.env.Environment;

import io.vanillabp.camunda7.engine.Camunda7KeysBelowOtherAdapters;

/**
 * Ends the start on Spring Boot where a key of this adapter stands below the id of an adapter of
 * another type, see {@link Camunda7KeysBelowOtherAdapters}.
 * <p>
 * The platform's check for keys nobody reads counts a key as read when a
 * {@code @ConfigurationProperties} class binds it. {@link VanillaBpCamunda7Properties} binds its
 * keys below every adapter id, so <code>vanillabp.adapters.c8.table-prefix</code> counts as read
 * although nothing reads it. This check takes the keys each class below <code>vanillabp</code>
 * binds from the types of the classes, the way Spring Boot binds a JavaBean, and compares the
 * configuration against them when every singleton exists. See decision 74 in the repository's
 * DECISIONS.md.
 */
public class Camunda7KeysBelowOtherAdaptersCheck implements SmartInitializingSingleton, ApplicationContextAware {

  private static final String PREFIX = "vanillabp";

  private final Collection<String> camunda7AdapterIds;

  private final Environment environment;

  private ApplicationContext applicationContext;

  /**
   * Registered by {@link Camunda7AdapterBeanRegistrar}, once per application.
   *
   * @param camunda7AdapterIds The ids of the configured adapters of type <code>camunda7</code>
   * @param environment The environment of the application, which holds the keys
   */
  public Camunda7KeysBelowOtherAdaptersCheck(
      final Collection<String> camunda7AdapterIds,
      final Environment environment) {

    this.camunda7AdapterIds = List.copyOf(camunda7AdapterIds);
    this.environment = environment;

  }

  @Override
  public void setApplicationContext(
      final ApplicationContext applicationContext) {

    this.applicationContext = applicationContext;

  }

  /**
   * Runs the check once every singleton exists, so every class below <code>vanillabp</code> is
   * known.
   *
   * @throws IllegalStateException Naming every key of this adapter below an id of another type
   */
  @Override
  public void afterSingletonsInstantiated() {

    final var keysThisAdapterReads = new ArrayList<String>();
    final var keysOtherPartsRead = new ArrayList<String>();
    for (final var binding : ConfigurationPropertiesBean
        .getAll(applicationContext)
        .values()) {
      final var prefix = binding
          .getAnnotation()
          .prefix()
          .isEmpty()
              ? binding
                  .getAnnotation()
                  .value()
              : binding
                  .getAnnotation()
                  .prefix();
      if (!PREFIX.equals(prefix) && !prefix.startsWith(PREFIX
          + ".")) {
        continue;
      }
      final var type = org.springframework.util.ClassUtils.getUserClass(binding
          .getInstance()
          .getClass());
      final var keys = type == VanillaBpCamunda7Properties.class
          ? keysThisAdapterReads
          : keysOtherPartsRead;
      addKeysOf(prefix, ResolvableType.forClass(type), new HashSet<>(), keys);
    }

    Camunda7KeysBelowOtherAdapters
        .endTheStartOnKeysBelowOtherAdapters(
            camunda7AdapterIds, keysThisAdapterReads, keysOtherPartsRead, propertyNames(environment));

  }

  /**
   * Adds the keys a type binds, as patterns: a map adds <code>*</code> for its key, a list adds
   * <code>[*]</code> to its name. A type of VanillaBP is followed into its properties, every
   * other type is one value.
   */
  private static void addKeysOf(
      final String position,
      final ResolvableType type,
      final Set<Class<?>> typesAbove,
      final List<String> keys) {

    final var raw = type.resolve(Object.class);
    if (Map.class.isAssignableFrom(raw)) {
      addKeysOf(position
          + ".*",
          type
              .asMap()
              .getGeneric(1),
          typesAbove, keys);
      return;
    }
    if (Collection.class.isAssignableFrom(raw)) {
      addKeysOf(position
          + "[*]",
          type
              .asCollection()
              .getGeneric(0),
          typesAbove, keys);
      return;
    }
    if (raw.isArray()) {
      addKeysOf(position
          + "[*]", type.getComponentType(), typesAbove, keys);
      return;
    }
    if (raw.isEnum() || BeanUtils.isSimpleValueType(raw) || !raw
        .getName()
        .startsWith("io.vanillabp.") || !typesAbove.add(raw)) {
      keys.add(position);
      return;
    }
    for (final var property : BeanUtils.getPropertyDescriptors(raw)) {
      if ((property.getReadMethod() == null) || "class".equals(property.getName())) {
        continue;
      }
      addKeysOf(position
          + "."
          + property.getName(),
          ResolvableType.forMethodReturnType(property
              .getReadMethod(), raw),
          typesAbove, keys);
    }
    typesAbove.remove(raw);

  }

  /**
   * Every key of a property source which can list its keys, as written there: the steps in their
   * original form, a step which holds a dot in double quotes, the index of a list element in
   * brackets.
   */
  private static List<String> propertyNames(
      final Environment environment) {

    final var names = new ArrayList<String>();
    for (final var source : ConfigurationPropertySources.get(environment)) {
      if (!(source instanceof IterableConfigurationPropertySource iterable)) {
        continue;
      }
      iterable
          .stream()
          .forEach(name -> names.add(dottedName(name)));
    }
    return names;

  }

  private static String dottedName(
      final ConfigurationPropertyName name) {

    final var result = new StringBuilder();
    for (var index = 0; index < name.getNumberOfElements(); ++index) {
      final var element = name.getElement(index, ConfigurationPropertyName.Form.ORIGINAL);
      if (name.isNumericIndex(index)) {
        result
            .append('[')
            .append(element)
            .append(']');
        continue;
      }
      if (index > 0) {
        result.append('.');
      }
      if (element.contains(".")) {
        result
            .append('"')
            .append(element)
            .append('"');
      } else {
        result.append(element);
      }
    }
    return result.toString();

  }

}
