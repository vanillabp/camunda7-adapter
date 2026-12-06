package io.vanillabp.camunda7.engine;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The edges of {@link Camunda7KeysBelowOtherAdapters}: a key another part reads as well, an id
 * which holds a dot, list elements and keys which name no adapter id. The four levels in a
 * booted application are {@code Camunda7KeysBelowAnotherAdapterTypeEndTheStartTest} in
 * quarkus/deployment.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7KeysBelowOtherAdaptersTest {

  private static final List<String> OWN = List.of(
      "vanillabp.adapters.*.table-prefix",
      "vanillabp.adapters.*.tenant-id",
      "vanillabp.adapters.*.engine-plugins.*.properties.*",
      "vanillabp.workflow-modules.*.adapters.*.tenant-id",
      "vanillabp.workflow-modules.*.workflows.*.tasks.*.adapters.*.allow-listeners",
      "vanillabp.ignore-suspended-process-definitions");

  private static final List<String> OTHERS = List.of(
      "vanillabp.adapters.*.type",
      "vanillabp.adapters.*.tenant-id",
      "vanillabp.workflow-modules.*.workflows.*.declared-aggregate-values[*]");

  private static void check(
      final String... propertyNames) {

    Camunda7KeysBelowOtherAdapters.endTheStartOnKeysBelowOtherAdapters(List.of("c7"), OWN, OTHERS, List.of(
        propertyNames));

  }

  @Test
  @DisplayName("A key below an id of another type ends the start, below a Camunda 7 id it does not")
  public void aKeyBelowAnotherTypeEndsTheStart() {

    assertDoesNotThrow(() -> check("vanillabp.adapters.c7.table-prefix", "vanillabp.adapters.c8.type"));
    final var refusal = assertThrows(IllegalStateException.class, () -> check(
        "vanillabp.adapters.c7.table-prefix",
        "vanillabp.adapters.c8.table-prefix",
        "vanillabp.workflow-modules.m.workflows.w.tasks.t.adapters.c8.allow-listeners"));
    assertEquals("""
        These keys are read only below a Camunda 7 adapter id:
          - 'vanillabp.adapters.c8.table-prefix': adapter 'c8' is no Camunda 7 adapter, so nothing reads this key.
          - 'vanillabp.workflow-modules.m.workflows.w.tasks.t.adapters.c8.allow-listeners': adapter 'c8' is no \
        Camunda 7 adapter, so nothing reads this key.
        Write each of them below a Camunda 7 adapter id (c7), or remove it.""", refusal.getMessage());

  }

  @Test
  @DisplayName("A key which another part reads as well is left alone")
  public void aKeyAnotherPartReadsIsLeftAlone() {

    assertDoesNotThrow(() -> check("vanillabp.adapters.c8.tenant-id", "vanillabp.adapters.c8.tenantId"));
    final var refusal = assertThrows(IllegalStateException.class, () -> check(
        "vanillabp.workflow-modules.m.adapters.c8.tenant-id"));
    assertTrue(refusal
        .getMessage()
        .contains("'vanillabp.workflow-modules.m.adapters.c8.tenant-id': adapter 'c8' is no Camunda 7 adapter"),
        refusal.getMessage());

  }

  @Test
  @DisplayName("Names are compared without case, dashes and underscores, the id as it is written")
  public void relaxedNames() {

    assertDoesNotThrow(() -> Camunda7KeysBelowOtherAdapters.endTheStartOnKeysBelowOtherAdapters(
        List.of("myC7"), OWN, OTHERS, List.of("vanillabp.adapters.myC7.tablePrefix")));
    final var refusal = assertThrows(IllegalStateException.class, () -> check("vanillabp.adapters.c8.TABLE_PREFIX"));
    assertTrue(refusal
        .getMessage()
        .contains("'vanillabp.adapters.c8.TABLE_PREFIX': adapter 'c8' is no Camunda 7 adapter"), refusal.getMessage());

  }

  @Test
  @DisplayName("An id which holds a dot is read from its quotes")
  public void anIdInQuotes() {

    assertDoesNotThrow(() -> Camunda7KeysBelowOtherAdapters.endTheStartOnKeysBelowOtherAdapters(
        List.of("c7.eu"), OWN, OTHERS, List.of("vanillabp.adapters.\"c7.eu\".engine-plugins.spin.properties.a")));
    final var refusal = assertThrows(IllegalStateException.class, () -> check(
        "vanillabp.adapters.\"c8.eu\".engine-plugins.spin.properties.a"));
    assertTrue(refusal
        .getMessage()
        .contains("adapter 'c8.eu' is no Camunda 7 adapter"), refusal.getMessage());

  }

  @Test
  @DisplayName("Keys which name no adapter id and keys of other parts are not looked at")
  public void keysWithoutAnAdapterId() {

    assertDoesNotThrow(() -> check(
        "vanillabp.ignore-suspended-process-definitions",
        "vanillabp.workflow-modules.m.workflows.w.declared-aggregate-values[0]",
        "vanillabp.adapters",
        "VANILLABP_ADAPTERS_C8_TABLE_PREFIX",
        "quarkus.datasource.db-kind"));

  }

  @Test
  @DisplayName("Without any Camunda 7 adapter id the message says so")
  public void withoutCamunda7AdapterIds() {

    final var refusal = assertThrows(IllegalStateException.class, () -> Camunda7KeysBelowOtherAdapters
        .endTheStartOnKeysBelowOtherAdapters(List.of(), OWN, OTHERS, List.of("vanillabp.adapters.c8.table-prefix")));
    assertTrue(refusal
        .getMessage()
        .contains("Write each of them below a Camunda 7 adapter id (there is none yet), or remove it."),
        refusal.getMessage());

  }

}
