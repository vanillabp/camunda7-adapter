package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.Optional;

import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.variable.Variables;
import org.camunda.bpm.engine.variable.value.ObjectValue;
import org.camunda.spin.spi.DataFormatConfigurator;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.transaction.support.TransactionTemplate;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * An object variable which the application's own code writes, holding a
 * <code>LocalDate</code> and an <code>Optional</code>. The plain
 * <code>SpinProcessEnginePlugin</code> registers no Jackson module. So the application
 * registers them itself, with a {@link DataFormatConfigurator} named in
 * <code>META-INF/services</code>, as <code>UPGRADE.md</code> shows.
 * <p>
 * The service file is written while this class runs and deleted afterwards. SPIN keeps its
 * data formats once per JVM and reads the service files of the whole class path. A file in
 * the test resources would reach every test class of this module. And a file committed under
 * the name of a Camunda class keeps that name in the generated fork adapters, while the
 * class name used here is renamed with the code.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
@SpringBootTest(classes = TestApplication.class, properties = {
    "spring.datasource.url=jdbc:h2:mem:c7-own-java-time-variables-it;DB_CLOSE_DELAY=-1", "vanillabp.workflow-modules.c7-it.adapters.c7.resources-location=classpath*:c7-it/java-time", "vanillabp.adapters.c7.serialization-format=application/json", "vanillabp.adapters.c7.engine-plugins.spin.plugin-class=org.camunda.spin.plugin.impl.SpinProcessEnginePlugin"
})
@DirtiesContext
public class Camunda7OwnJavaTimeVariablesInSpinIT {

  /**
   * A value of the application's own, as its code might store it.
   *
   * @param dueDate A date, which needs the module JSR310
   * @param dueLater An optional, which needs the module Jdk8
   */
  public record OwnSchedule(LocalDate dueDate, Optional<LocalDate> dueLater) {
  }

  private static Path serviceFile;

  @Autowired
  private RuntimeService runtimeService;

  @Autowired
  private TransactionTemplate transactionTemplate;

  @Autowired
  private JavaTimeWorkflowService javaTimeService;

  @BeforeAll
  static void registerTheConfiguratorBeforeTheEngineStarts() throws IOException, URISyntaxException {

    final var testClasses = Path
        .of(
            JavaTimeForSpin.class
                .getProtectionDomain()
                .getCodeSource()
                .getLocation()
                .toURI());
    serviceFile = testClasses.resolve("META-INF/services/"
        + DataFormatConfigurator.class.getName());
    Files.createDirectories(serviceFile.getParent());
    Files.writeString(serviceFile, JavaTimeForSpin.class.getName());

  }

  @AfterAll
  static void removeTheConfigurator() throws IOException {

    Files.deleteIfExists(serviceFile);

  }

  @Test
  @DisplayName("A configurator in META-INF/services lets SPIN write and read a LocalDate and an Optional")
  void theConfiguratorLetsSpinCarryJavaTime() {

    final var aggregateId = transactionTemplate.execute(status -> {
      final var aggregate = new JavaTimeAggregate();
      aggregate.fillWithTheSample();
      return javaTimeService
          .start(aggregate)
          .getId();
    });
    final var workflow = AwaitPhaseTwo
        .untilAvailable(
            () -> runtimeService
                .createProcessInstanceQuery()
                .processDefinitionKey("JavaTimeInSpin")
                .processInstanceBusinessKey(String.valueOf(aggregateId))
                .singleResult(),
            "the workflow 'JavaTimeInSpin' of aggregate %s has to reach the engine".formatted(aggregateId));

    final var written = new OwnSchedule(LocalDate.of(2027, 3, 4), Optional.of(LocalDate.of(2027, 4, 5)));
    runtimeService
        .setVariable(
            workflow.getId(),
            "ownSchedule",
            Variables
                .objectValue(written)
                .serializationDataFormat("application/json")
                .create());

    assertEquals(written, runtimeService.getVariable(workflow.getId(), "ownSchedule"));
    // the starter of version 1 registered the module with the same defaults. So this is the
    // form in which a database of version 1 holds such a date
    final var json = ((ObjectValue) runtimeService.getVariableTyped(workflow.getId(), "ownSchedule", false))
        .getValueSerialized();
    assertTrue(json.contains("\"dueDate\":[2027,3,4]"), json);

  }

}
