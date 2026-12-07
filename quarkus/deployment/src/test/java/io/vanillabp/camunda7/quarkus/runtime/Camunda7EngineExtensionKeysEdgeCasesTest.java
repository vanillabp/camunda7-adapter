package io.vanillabp.camunda7.quarkus.runtime;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The cases of {@link Camunda7EngineExtensionKeys} which a boot of Quarkus does not show
 * cheaply: environment variables, several adapter ids, the name of a fork, keys which only look
 * similar, and keys which an additional key of a fork replaces.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7EngineExtensionKeysEdgeCasesTest {

  @Test
  public void anEnvironmentVariableIsFoundAsWell() {

    final var failure = assertThrows(IllegalStateException.class, () -> Camunda7EngineExtensionKeys
        .endTheStartOnExtensionKeys("camunda", List.of("c7"), List.of("QUARKUS_CAMUNDA_GENERIC_CONFIG_HISTORY",
            "QUARKUS_CAMUNDA_DATASOURCE"), Map.of()));
    assertTrue(failure
        .getMessage()
        .contains("'QUARKUS_CAMUNDA_GENERIC_CONFIG_HISTORY': Write 'vanillabp.adapters.c7.history-level' instead."),
        failure::getMessage);
    assertTrue(failure
        .getMessage()
        .contains("'QUARKUS_CAMUNDA_DATASOURCE': Write 'vanillabp.adapters.c7.data-source-name' instead."),
        failure::getMessage);

  }

  @Test
  public void severalAdapterIdsAreNamedOnce() {

    final var failure = assertThrows(IllegalStateException.class, () -> Camunda7EngineExtensionKeys
        .endTheStartOnExtensionKeys("camunda", List.of("a", "b"), List.of("quarkus.camunda.generic-config"
            + ".history-time-to-live", "quarkus.camunda.something-else"), Map.of()));
    assertTrue(failure
        .getMessage()
        .contains("Write 'vanillabp.adapters.<id>.history-time-to-live' instead. It takes an ISO-8601 duration "
            + "of whole days: write 'P30D' for 30 days."),
        failure::getMessage);
    assertTrue(failure
        .getMessage()
        .contains("'quarkus.camunda.something-else': Nothing in VanillaBP reads this key. Remove it."),
        failure::getMessage);
    assertTrue(failure
        .getMessage()
        .contains("write it once for each Camunda 7 adapter id that needs it (a, b)."), failure::getMessage);

  }

  @Test
  public void aForkChecksTheKeysOfItsOwnName() {

    final var failure = assertThrows(IllegalStateException.class, () -> Camunda7EngineExtensionKeys
        .endTheStartOnExtensionKeys("operaton", List.of("op"), List.of("quarkus.operaton.generic-config"
            + ".\"database-schema-update\"", "quarkus.camunda.datasource"), Map.of()));
    assertTrue(failure
        .getMessage()
        .contains("Write 'vanillabp.adapters.op.database-schema-update' instead."), failure::getMessage);
    assertFalse(failure
        .getMessage()
        .contains("quarkus.camunda.datasource"), failure::getMessage);

  }

  @Test
  public void otherKeysAreLeftAlone() {

    assertDoesNotThrow(() -> Camunda7EngineExtensionKeys
        .endTheStartOnKeysOfTheEngineExtension(List.of("c7"), List.of("quarkus.camundafoo.x", "quarkus.datasource"
            + ".db-kind", "camunda.bpm.history-level", "vanillabp.adapters.c7.type"), Map.of()));

  }

  @Test
  public void aReplacedKeyNamesTheAdditionalKeyInEveryForm() {

    final var replaced = Map.of("generic-config.job-executor-acquire-with-skip-locked",
        "job-executor.acquire-with-skip-locked");
    final var failure = assertThrows(IllegalStateException.class, () -> Camunda7EngineExtensionKeys
        .endTheStartOnExtensionKeys("operaton", List.of("op"), List.of(
            "quarkus.operaton.generic-config.job-executor-acquire-with-skip-locked",
            "QUARKUS_OPERATON_GENERIC_CONFIG_JOB_EXECUTOR_ACQUIRE_WITH_SKIP_LOCKED",
            "quarkus.operaton.generic-config.job-executor-acquire-without-skip-locked"), replaced));
    final var newKey = ": Write 'vanillabp.adapters.op.job-executor.acquire-with-skip-locked' instead.";
    assertTrue(failure
        .getMessage()
        .contains("'quarkus.operaton.generic-config.job-executor-acquire-with-skip-locked'"
            + newKey),
        failure::getMessage);
    assertTrue(failure
        .getMessage()
        .contains("'QUARKUS_OPERATON_GENERIC_CONFIG_JOB_EXECUTOR_ACQUIRE_WITH_SKIP_LOCKED'"
            + newKey),
        failure::getMessage);
    // the group 'generic-config' of the adapter still covers its other keys
    assertTrue(failure
        .getMessage()
        .contains("'quarkus.operaton.generic-config.job-executor-acquire-without-skip-locked': VanillaBP has no "
            + "key for this."),
        failure::getMessage);

  }

  @Test
  public void aReplacedKeyWhichTheAdapterHasAHintForEndsTheStart() {

    final var failure = assertThrows(IllegalStateException.class, () -> Camunda7EngineExtensionKeys
        .endTheStartOnExtensionKeys("camunda", List.of("c7"), List.of(), Map.of("generic-config.history",
            "history-of-the-fork")));
    assertTrue(failure
        .getMessage()
        .contains("The additional key 'history-of-the-fork' replaces the Quarkus extension key "
            + "'generic-config.history'. The adapter already says what to write instead of that key."),
        failure::getMessage);

  }

}
