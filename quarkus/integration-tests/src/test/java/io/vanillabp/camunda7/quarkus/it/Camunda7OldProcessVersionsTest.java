package io.vanillabp.camunda7.quarkus.it;

import static io.vanillabp.integration.adapter.migration.workflowtask.DeployedProcessVersionsCheck.A_VERSION_OF_A_PROCESS;
import static io.vanillabp.integration.adapter.migration.workflowtask.DeployedProcessVersionsCheck.STILL_RUN_ON_THIS_VERSION;
import static io.vanillabp.integration.test.utils.TestCoverageUtils.testCoverageJavaAgent;
import static io.vanillabp.integration.test.utils.TestJvmArgs.quarkusProdModeTestDefaults;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusProdModeTest;
import io.restassured.RestAssured;
import io.vanillabp.integration.test.utils.OneFreePortPerJvm;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The startup check on Quarkus about the versions the engine still holds. An application
 * only ever brings its newest model. But its {@code @WorkflowTask} methods have to keep
 * serving the workflows which still run on the versions before it. So the check reads the
 * engine's own models, counts the workflows on them, and reports what the application no
 * longer serves.
 * <p>
 * <strong>Why this test looked impossible.</strong> The check has nothing to report unless
 * two generations of one model met one database. And a Quarkus prod-mode test builds its
 * application once and boots it once per class. But it does not have to. Here the
 * application is built once and STARTED TWICE, because three things this repository already
 * has fit together:
 * <ul>
 * <li>{@code QuarkusProdModeTest} can stop and start the built artifact on demand.</li>
 * <li>the resources location is runtime configuration. The build-time resource index was
 * made for that. So one archive can carry both models, and a boot picks the one it
 * deploys.</li>
 * <li>the datasource url is runtime configuration too. So the two boots can meet on a file
 * database which outlives the first JVM.</li>
 * </ul>
 * The alternative was to measure this one check on Spring Boot only, and to write that into
 * the coverage gate. That would have been the first entry of a list which grows.
 * <p>
 * Both boots run the new model. The old one comes in between, the way a node which still
 * runs the older release deploys it during a rolling deployment. It comes through the
 * engine, while the first boot runs, so the engine numbers it 2. The application cannot
 * deploy it itself. A start refuses to deploy a version while a task of it has no method
 * for that version, and the old model has such a task. The second boot deploys the new
 * model again, as version 3.
 * <p>
 * What the second boot finds: version 2 with a workflow parked in the task which the new
 * model dropped, a method which still serves that task for that version, and a method which
 * names a version the engine never held.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class Camunda7OldProcessVersionsTest {

  private static final String MODULE_ID = "c7-versions";

  private static final int PORT = OneFreePortPerJvm.getPort();

  /**
   * A file database, not an in-memory one. The first application's JVM is gone before the
   * second one boots, and this test is about the two of them meeting.
   */
  private static final Path DATABASE = Path
      .of("target", "c7-old-process-versions")
      .toAbsolutePath();

  static {
    // a database left behind by an earlier build would hold workflows which this run
    // never started. And the check would report them
    removeTheDatabaseOfAnEarlierBuild();
  }

  @RegisterExtension
  static final QuarkusProdModeTest prodModeTest = new QuarkusProdModeTest()
      .withApplicationRoot(jar -> jar
          .addPackage("io.vanillabp.camunda7.quarkus.test.versions")
          .addAsResource("old-versions/application.yaml", "application.yaml")
          .addAsResource(
              "c7-versions/v1/old-process-versions.bpmn",
              "c7-versions/v1/old-process-versions.bpmn")
          .addAsResource(
              "c7-versions/v2/old-process-versions.bpmn",
              "c7-versions/v2/old-process-versions.bpmn")
          .addAsResource("workflow-module-descriptor/c7-versions", "META-INF/workflow-module"))
      // JVM args needed for tracking coverage. See this module's POM for the
      // systemPropertyVariables which feed 'jacoco.agent'
      .setJVMArgs(testCoverageJavaAgent(quarkusProdModeTestDefaults()))
      .setRun(true)
      .setRuntimeProperties(theBootDeploying("v2"));

  /**
   * How long the test waits for the workflow of the first boot to park in the task which the
   * new model drops. It is generous, because a build machine which runs other builds may be
   * slow.
   */
  private static final long PATIENCE = 60000;

  /**
   * What one boot of this application is configured with. Both values are runtime
   * configuration. That lets one built artifact be two generations of an application.
   *
   * @param generation The directory of the model generation this boot deploys
   * @return The runtime properties of that boot
   */
  private static Map<String, String> theBootDeploying(
      final String generation) {

    final var properties = new LinkedHashMap<String, String>();
    properties.put("quarkus.http.port", Integer.toString(PORT));
    properties.put("quarkus.datasource.jdbc.url", "jdbc:h2:file:%s".formatted(DATABASE));
    properties
        .put(
            "vanillabp.workflow-modules.%s.adapters.c7.resources-location".formatted(MODULE_ID),
            "classpath:c7-versions/%s".formatted(generation));
    return properties;

  }

  private static void removeTheDatabaseOfAnEarlierBuild() {

    try {
      for (final var suffix : List.of(".mv.db", ".trace.db")) {
        Files.deleteIfExists(Path.of(DATABASE + suffix));
      }
    } catch (final IOException e) {
      throw new UncheckedIOException(e);
    }

  }

  @Test
  @DisplayName("the boot after a model change reports the version its workflows still run on")
  public void theSecondBootReportsWhatStillRunsOnTheOldVersion() throws Exception {

    deployTheOldModelAsAnotherNodeWould();
    startAWorkflowAndLetItParkInTheDroppedTask();

    prodModeTest.stop();
    prodModeTest.setRuntimeProperties(theBootDeploying("v2"));
    prodModeTest.start();

    final var reported = startupFindings();
    assertEveryVersionIsRegisteredWithTheJobExecutor();

    assertTrue(
        oneOf(
            reported,
            A_VERSION_OF_A_PROCESS.formatted("2", "OldProcessVersionsProcess"),
            STILL_RUN_ON_THIS_VERSION,
            "outfaded-versions"),
        () -> "one finding has to report the version the parked workflow runs on, count the "
            + "workflows on it and say how an operator retires a version: "
            + reported);
    // checked in the same shape which the case below asks NOT to be there. So if that
    // sentence is reworded, this fails, and the negative check does not just go quiet
    assertTrue(
        oneOf(
            reported,
            A_VERSION_OF_A_PROCESS.formatted("2", "OldProcessVersionsProcess"),
            "definition(s) 'servedForAnUnknownVersion'"),
        () -> "one finding has to name the task definition nobody serves for that version: "
            + reported);
    assertTrue(
        reported
            .stream()
            .noneMatch(entry -> entry.contains("definition(s) 'droppedFromTheNewModel'")),
        () -> "the task the version-2 method still serves must not be reported as unserved: "
            + reported);

  }

  /**
   * What the second boot registered with the job executor. The engine works deployment-aware,
   * and the deploy command registers only the deployment it makes. The workflow parked on
   * version 2 runs on a deployment which another node made, so only the adapter's
   * registration lets this node fetch its jobs.
   */
  @SuppressWarnings("unchecked")
  private static void assertEveryVersionIsRegisteredWithTheJobExecutor() {

    final Map<String, Object> jobExecutor = RestAssured
        .given()
        .baseUri("http://localhost")
        .port(PORT)
        .get("versions/job-executor")
        .then()
        .statusCode(200)
        .extract()
        // JsonPath, not Jackson: what JSON arrays turn into then does not depend on the
        // Jackson modules on the class path
        .jsonPath()
        .getMap("$");
    assertEquals(Boolean.TRUE, jobExecutor.get("deploymentAware"),
        "the engine works deployment-aware, as in version 1");
    final var ofTheWorkflowModule = (List<String>) jobExecutor.get("ofTheWorkflowModule");
    assertEquals(
        3,
        ofTheWorkflowModule.size(),
        () -> "the first boot, the other node and the second boot each made a deployment: "
            + jobExecutor);
    assertTrue(
        ((List<String>) jobExecutor.get("registered")).containsAll(ofTheWorkflowModule),
        () -> "every deployment of the workflow module is registered, the older versions included: "
            + jobExecutor);

  }

  /**
   * Deploys the old model while the first boot runs, as a node which still runs the older
   * release would.
   */
  private void deployTheOldModelAsAnotherNodeWould() {

    RestAssured
        .given()
        .baseUri("http://localhost")
        .port(PORT)
        .post("versions/old-model")
        .then()
        .statusCode(204);

  }

  /**
   * Starts a workflow on the old model and waits until it sits in the task which the new
   * model no longer has. That parked workflow is the whole point. Without it the engine would
   * hold an older version which nobody runs on, and the check would have nothing to say.
   */
  private void startAWorkflowAndLetItParkInTheDroppedTask() throws InterruptedException {

    final var aggregateId = RestAssured
        .given()
        .baseUri("http://localhost")
        .port(PORT)
        .post("versions/workflows")
        .then()
        .statusCode(200)
        .extract()
        .asString();

    final var deadline = System.currentTimeMillis() + PATIENCE;
    for (;;) {
      final var parked = aggregates()
          .stream()
          .anyMatch(aggregate -> aggregate.startsWith(aggregateId
              + "|") && !aggregate.endsWith("|null"));
      if (parked) {
        return;
      }
      assertTrue(
          System.currentTimeMillis() < deadline,
          () -> "the workflow never parked in the task the new model drops: "
              + aggregates());
      Thread.sleep(250);
    }

  }

  private List<String> aggregates() {

    return RestAssured
        .given()
        .baseUri("http://localhost")
        .port(PORT)
        .get("versions/aggregates")
        .then()
        .statusCode(200)
        .extract()
        .jsonPath()
        .getList("$", String.class);

  }

  /**
   * What the last start found, one line per finding: its scope, a colon and its message, as
   * VanillaBP logs a single finding. Read from the running application, because the console
   * output mixes the lines of all findings.
   */
  private static List<String> startupFindings() {

    final List<Map<String, String>> findings = RestAssured
        .given()
        .baseUri("http://localhost")
        .port(PORT)
        .get("versions/startup-findings")
        .then()
        .statusCode(200)
        .extract()
        .jsonPath()
        .getList("$");
    return findings
        .stream()
        .map(finding -> finding.get("scope") == null
            ? finding.get("message")
            : finding.get("scope")
                + ": "
                + finding.get("message"))
        .toList();

  }

  private static boolean oneOf(
      final List<String> findings,
      final String... words) {

    return findings
        .stream()
        .anyMatch(entry -> java.util.Arrays
            .stream(words)
            .allMatch(entry::contains));

  }

}
