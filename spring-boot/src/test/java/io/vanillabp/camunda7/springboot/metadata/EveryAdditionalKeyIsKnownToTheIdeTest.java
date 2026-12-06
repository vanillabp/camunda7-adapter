package io.vanillabp.camunda7.springboot.metadata;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.configurationmetadata.ConfigurationMetadataRepositoryJsonBuilder;

import io.vanillabp.camunda7.Camunda7Adapter;
import io.vanillabp.camunda7.engine.Camunda7AdditionalKeys;
import io.vanillabp.camunda7.engine.Camunda7AdditionalSettings;
import io.vanillabp.camunda7.springboot.additionalkeys.Camunda7ExclusiveAcquisitionKeys;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.test.utils.springboot.SpringBootTestApplication;

/**
 * Holds the keys a fork adds with {@link Camunda7AdditionalKeys} against the configuration
 * metadata an IDE reads. A fork cannot add a line to this module's
 * <code>additional-spring-configuration-metadata.json</code> without a conflict at the next sync.
 * So it describes its keys in a <code>META-INF/spring-configuration-metadata.json</code> of its own,
 * in the jar which holds its implementation. Spring Boot's tools read that file from every jar and
 * merge them, as they merge the files of all starters.
 * <p>
 * Like {@link EveryKeyIsKnownToTheIdeTest}, a key is described under the adapter id which is also
 * the adapter type. In this repository no implementation is on the class path, so the first test
 * finds nothing to check. In a fork it checks the fork's own keys.
 */
@ExtendWith(SuppressOutputExtension.class)
public class EveryAdditionalKeyIsKnownToTheIdeTest {

  private static final String METADATA = "META-INF/spring-configuration-metadata.json";

  private static final String DESCRIBED_ADAPTER_LEVEL = "vanillabp.adapters."
      + Camunda7Adapter.ADAPTER_TYPE
      + ".";

  @Test
  @DisplayName("every additional key on the class path is described with its type")
  public void everyAdditionalKeyOnTheClassPathIsDescribed() throws IOException {

    final var missing = keysNotDescribed(getClass().getClassLoader());
    assertTrue(
        missing.isEmpty(),
        "describe these keys with a type and a description in the META-INF/spring-configuration-metadata.json "
            + "next to their implementation: "
            + missing);

  }

  @Test
  @DisplayName("a key described in the metadata file of a fork is found")
  public void aKeyDescribedByAForkIsFound() throws IOException {

    try (var application = applicationWithTheForksKey(true)) {
      assertEquals(List.of(), keysNotDescribed(application.getClassLoader()));
    }

  }

  @Test
  @DisplayName("a key without a description is named")
  public void aKeyWithoutADescriptionIsNamed() throws IOException {

    try (var application = applicationWithTheForksKey(false)) {
      assertEquals(
          List.of(DESCRIBED_ADAPTER_LEVEL
              + Camunda7ExclusiveAcquisitionKeys.ACQUIRE_EXCLUSIVE
              + " (not described)"),
          keysNotDescribed(application.getClassLoader()));
    }

  }

  private static SpringBootTestApplication applicationWithTheForksKey(
      final boolean described) throws IOException {

    final var builder = SpringBootTestApplication
        .builder()
        .addResource(
            "META-INF/services/"
                + Camunda7AdditionalKeys.class.getName(),
            Camunda7ExclusiveAcquisitionKeys.class.getName());
    if (described) {
      try (var in = EveryAdditionalKeyIsKnownToTheIdeTest.class
          .getClassLoader()
          .getResourceAsStream("additional-keys/spring-configuration-metadata.json")) {
        builder.addResource(METADATA, Objects
            .requireNonNull(in, "the metadata of the test is missing")
            .readAllBytes());
      }
    }
    return builder.build();

  }

  /**
   * The additional keys the class loader finds which no metadata file of the class loader
   * describes with a description and the declared type.
   */
  private static List<String> keysNotDescribed(
      final ClassLoader classLoader) throws IOException {

    final var builder = ConfigurationMetadataRepositoryJsonBuilder.create(StandardCharsets.UTF_8);
    final var files = classLoader.getResources(METADATA);
    while (files.hasMoreElements()) {
      try (InputStream in = files
          .nextElement()
          .openStream()) {
        builder.withJsonResource(in);
      }
    }
    final var metadata = builder
        .build()
        .getAllProperties();

    final var result = new ArrayList<String>();
    final var implementations = Camunda7AdditionalSettings.load(classLoader);
    for (final var implementation : implementations) {
      for (final var key : implementation.keys()) {
        final var name = DESCRIBED_ADAPTER_LEVEL + key.name();
        final var entry = metadata.get(name);
        if ((entry == null) || (entry.getDescription() == null) || entry
            .getDescription()
            .isBlank()) {
          result.add(name
              + " (not described)");
        } else if (!key
            .type()
            .getName()
            .equals(entry.getType())) {
              result.add(name + " (type %s, not %s)".formatted(entry.getType(), key.type().getName()));
            }
      }
    }
    return new ArrayList<>(new TreeSet<>(result));

  }

}
