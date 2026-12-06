package io.vanillabp.camunda7.engine;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Finds keys of this adapter which stand below the id of an adapter of another type.
 * <p>
 * In an application with two adapters, for example Camunda 7 and Camunda 8, the configuration
 * mappings of both adapters together decide which keys are known. The mapping of this adapter
 * knows <code>table-prefix</code> below every adapter id, whatever its type. So
 * <code>vanillabp.adapters.c8.table-prefix</code> passes the check for unknown keys, although
 * the Camunda 8 adapter does not read it and this adapter reads it only for its own ids. This
 * class finds such a key, so that the start can end with a message which says where to write it.
 * <p>
 * A key which the mapping of another part reads as well is left alone. The Camunda 8 adapter
 * reads <code>tenant-id</code> too, so <code>vanillabp.adapters.c8.tenant-id</code> is right. And
 * a fork of Camunda 7 reads every key of this adapter. Which keys the other parts read is given
 * as patterns, so this class needs to know no other adapter.
 * <p>
 * Keys and patterns are written as dotted names. In a pattern, <code>*</code> stands for one
 * step of any name, such as an adapter id or a workflow module id. A step which holds a dot is
 * written in double quotes. The other steps are compared the way both platforms bind them: case,
 * dashes and underscores do not matter. The adapter id of a key is the step after the first
 * <code>adapters</code> which the pattern leaves open. This covers all four levels: the adapter,
 * the workflow module, the workflow and the task. See decision 74 in the repository's
 * DECISIONS.md.
 */
public final class Camunda7KeysBelowOtherAdapters {

  private Camunda7KeysBelowOtherAdapters() {

    // only static methods

  }

  /**
   * Ends the start where a key of this adapter stands below an id which is no Camunda 7 adapter
   * id, and no other part reads it there.
   *
   * @param camunda7AdapterIds The ids of the configured adapters of type <code>camunda7</code>
   * @param keysThisAdapterReads The patterns of the keys this adapter reads
   * @param keysOtherPartsRead The patterns of the keys the platform and every other adapter or
   *     extension read
   * @param propertyNames Every property name of the configuration
   * @throws IllegalStateException Naming every such key and where to write it instead
   */
  public static void endTheStartOnKeysBelowOtherAdapters(
      final Collection<String> camunda7AdapterIds,
      final Collection<String> keysThisAdapterReads,
      final Collection<String> keysOtherPartsRead,
      final Iterable<String> propertyNames) {

    final var own = keysThisAdapterReads
        .stream()
        .map(Camunda7KeysBelowOtherAdapters::stepsOf)
        .toList();
    final var others = keysOtherPartsRead
        .stream()
        .map(Camunda7KeysBelowOtherAdapters::stepsOf)
        .toList();
    final var findings = new ArrayList<String>();
    for (final var propertyName : propertyNames) {
      final var steps = stepsOf(propertyName);
      final var adapterId = own
          .stream()
          .filter(pattern -> matches(pattern, steps))
          .map(pattern -> adapterIdOf(pattern, steps))
          .filter(id -> id != null)
          .findFirst()
          .orElse(null);
      if ((adapterId == null) || camunda7AdapterIds.contains(adapterId)) {
        continue;
      }
      if (others
          .stream()
          .anyMatch(pattern -> matches(pattern, steps))) {
        continue;
      }
      findings.add(finding(propertyName, adapterId));
    }
    if (!findings.isEmpty()) {
      throw refusal(findings, camunda7AdapterIds);
    }

  }

  /**
   * One line of the message which ends the start: a key which stands below an adapter id of
   * another type.
   *
   * @param propertyName The key as the configuration writes it
   * @param adapterId The adapter id it stands below
   * @return The line
   */
  public static String finding(
      final String propertyName,
      final String adapterId) {

    return "  - '%s': adapter '%s' is no Camunda 7 adapter, so nothing reads this key.".formatted(propertyName,
        adapterId);

  }

  /**
   * The exception which ends the start for keys which stand below adapter ids of another type.
   *
   * @param findings One line per key, see {@link #finding}
   * @param camunda7AdapterIds The ids of the configured adapters of type <code>camunda7</code>
   * @return The exception to throw
   */
  public static IllegalStateException refusal(
      final List<String> findings,
      final Collection<String> camunda7AdapterIds) {

    return new IllegalStateException("""
        These keys are read only below a Camunda 7 adapter id:
        %s
        Write each of them below a Camunda 7 adapter id (%s), or remove it."""
        .formatted(String.join("\n", findings), camunda7AdapterIds.isEmpty()
            ? "there is none yet"
            : String.join(", ", camunda7AdapterIds)));

  }

  /**
   * The adapter id of a key, taken from the step after the first <code>adapters</code> which the
   * pattern leaves open.
   *
   * @return The id without quotes, or <code>null</code> if the pattern names no adapter id
   */
  private static String adapterIdOf(
      final List<String> pattern,
      final List<String> steps) {

    for (var index = 1; index < pattern.size(); ++index) {
      if ("*".equals(pattern.get(index)) && "adapters".equals(pattern.get(index - 1))) {
        return unquoted(steps.get(index));
      }
    }
    return null;

  }

  private static boolean matches(
      final List<String> pattern,
      final List<String> steps) {

    if (pattern.size() != steps.size()) {
      return false;
    }
    for (var index = 0; index < pattern.size(); ++index) {
      final var expected = pattern.get(index);
      if (!"*".equals(expected) && !relaxed(expected).equals(relaxed(steps.get(index)))) {
        return false;
      }
    }
    return true;

  }

  /**
   * A step the way both platforms compare names: case, dashes and underscores do not matter. So
   * <code>tablePrefix</code>, <code>table-prefix</code> and the <code>TABLE_PREFIX</code> of an
   * environment variable are one name.
   */
  private static String relaxed(
      final String step) {

    return unquoted(step)
        .replace("-", "")
        .replace("_", "")
        .toLowerCase(java.util.Locale.ROOT);

  }

  /**
   * The steps of a dotted name. A step in double quotes may hold dots. The index of a list
   * element is written as <code>[*]</code>, so that a pattern for a list matches every element.
   */
  private static List<String> stepsOf(
      final String name) {

    final var steps = new ArrayList<String>();
    final var step = new StringBuilder();
    var quoted = false;
    for (var index = 0; index < name.length(); ++index) {
      final var character = name.charAt(index);
      if (character == '"') {
        quoted = !quoted;
        step.append(character);
      } else if ((character == '.') && !quoted) {
        steps.add(withoutListIndex(step.toString()));
        step.setLength(0);
      } else {
        step.append(character);
      }
    }
    steps.add(withoutListIndex(step.toString()));
    return steps;

  }

  private static String withoutListIndex(
      final String step) {

    return step.replaceAll("\\[\\d+]$", "[*]");

  }

  private static String unquoted(
      final String step) {

    return (step.length() > 1) && step.startsWith("\"") && step.endsWith("\"")
        ? step.substring(1, step.length() - 1)
        : step;

  }

}
