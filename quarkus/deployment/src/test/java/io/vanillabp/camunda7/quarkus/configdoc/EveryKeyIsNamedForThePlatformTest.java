package io.vanillabp.camunda7.quarkus.configdoc;

import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.smallrye.config.ConfigMappings;
import io.vanillabp.camunda7.engine.Camunda7ConfigurationKeys;
import io.vanillabp.camunda7.quarkus.runtime.VanillaBpCamunda7Properties;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The keys which {@link Camunda7ConfigurationKeys} names are the keys which
 * {@link VanillaBpCamunda7Properties} maps below an adapter id, at all four levels. A key which is
 * mapped and not named can end a start which is right. One named key has no mapping, because it is
 * for Spring beans.
 */
@ExtendWith(SuppressOutputExtension.class)
public class EveryKeyIsNamedForThePlatformTest {

  private static final String FOR_SPRING_BOOT_ONLY = "vanillabp.adapters.*.beans-in-expressions";

  @Test
  @DisplayName("Every key mapped below an adapter id is named for the platform")
  public void everyMappedKeyIsNamed() {

    final var mapped = ConfigMappings
        .getProperties(ConfigMappings.ConfigClass.configClass(VanillaBpCamunda7Properties.class, "vanillabp"))
        .keySet()
        .stream()
        .filter(key -> key.contains(".adapters.*."))
        // SmallRye names a list a second time, with the index of its elements
        .map(key -> key.replace("[*]", ""))
        .collect(Collectors.toCollection(TreeSet::new));
    // one of each end, so a list which stops too early cannot pass
    Assertions.assertTrue(mapped.contains("vanillabp.adapters.*.engine-plugins.*.properties.*"), mapped::toString);
    Assertions.assertTrue(
        mapped.contains("vanillabp.workflow-modules.*.workflows.*.tasks.*.adapters.*.allow-listeners"),
        mapped::toString);

    final var named = Camunda7ConfigurationKeys
        .with(Set.of())
        .getKeyPatterns()
        .stream()
        // a map of plain texts is '**' for the platform, because its keys may hold dots
        .map(key -> key.replace(".**", ".*"))
        .collect(Collectors.toCollection(TreeSet::new));
    Assertions.assertTrue(named.remove(FOR_SPRING_BOOT_ONLY), "read on Spring Boot, so it has to be named");

    Assertions.assertEquals(mapped, named);

  }

}
