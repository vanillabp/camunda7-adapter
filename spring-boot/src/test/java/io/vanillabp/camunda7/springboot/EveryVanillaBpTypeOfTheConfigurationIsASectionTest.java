package io.vanillabp.camunda7.springboot;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.camunda7.engine.Camunda7EngineProperties;
import io.vanillabp.camunda7.engine.Camunda7JobExecutorProperties;
import io.vanillabp.camunda7.springboot.VanillaBpCamunda7Properties.Camunda7ModuleScopedProperties;
import io.vanillabp.camunda7.springboot.VanillaBpCamunda7Properties.Camunda7ScopedProperties;
import io.vanillabp.integration.test.utils.ConfigurationSections;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * Whether every type of VanillaBP in the overlay of this adapter is a section.
 * <p>
 * The platform binds each type from <code>io.vanillabp.</code> below <code>vanillabp</code>
 * as a section, so that a section written as <code>{}</code> keeps the keys another property
 * source sets below it. A type of VanillaBP which is a single value has no keys below it and
 * would lose what the user wrote. So a single value has to be a JDK type or an enum.
 */
@ExtendWith(SuppressOutputExtension.class)
public class EveryVanillaBpTypeOfTheConfigurationIsASectionTest {

  @Test
  @DisplayName("No type of VanillaBP in the overlay is bound as a single value")
  public void noTypeOfVanillaBpIsASingleValue() {

    final var found = ConfigurationSections.singleValuesOfVanillaBp(VanillaBpCamunda7Properties.class);

    assertTrue(found.isEmpty(), ConfigurationSections.describeSingleValues(found));

  }

  @Test
  @DisplayName("The walk really reaches the nested sections")
  public void theWalkReachesWhatItClaimsTo() {

    final var sections = ConfigurationSections.sectionsOf(VanillaBpCamunda7Properties.class);

    // one section behind a map, one below that, one behind two maps and one behind three. A
    // walk which stops early fails here. Otherwise it would find nothing, and the overlay
    // would look as if it kept the rule
    assertTrue(sections.contains(Camunda7EngineProperties.class), sections.toString());
    assertTrue(sections.contains(Camunda7JobExecutorProperties.class), sections.toString());
    assertTrue(sections.contains(Camunda7ModuleScopedProperties.class), sections.toString());
    assertTrue(sections.contains(Camunda7ScopedProperties.class), sections.toString());

  }

}
