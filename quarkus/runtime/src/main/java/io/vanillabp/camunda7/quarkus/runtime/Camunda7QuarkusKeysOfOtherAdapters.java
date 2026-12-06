package io.vanillabp.camunda7.quarkus.runtime;

import java.util.Collection;
import java.util.List;

import io.quarkus.runtime.annotations.Recorder;
import io.vanillabp.camunda7.engine.Camunda7KeysBelowOtherAdapters;

/**
 * Ends the start on Quarkus where a key of this adapter stands below the id of an adapter of
 * another type, see {@link Camunda7KeysBelowOtherAdapters}.
 * <p>
 * Which keys each mapping reads is known while Quarkus builds the application, because the build
 * knows the mappings of every extension. So the deployment module hands the patterns of the
 * mappings below <code>vanillabp</code> to this recorder, and the engine producer checks the
 * configuration against them at startup. The patterns of this adapter's own mapping are kept
 * apart from the patterns of all other mappings, the platform's included. See decision 74 in the
 * repository's DECISIONS.md.
 */
@Recorder
public class Camunda7QuarkusKeysOfOtherAdapters {

  private static volatile List<String> keysThisAdapterReads = List.of();

  private static volatile List<String> keysOtherPartsRead = List.of();

  /**
   * Quarkus builds the recorder while it builds the application, and once more when the
   * application starts.
   */
  public Camunda7QuarkusKeysOfOtherAdapters() {

  }

  /**
   * Remembers which keys the mappings below <code>vanillabp</code> read. The build of the
   * application calls it, and the call is replayed at every start.
   *
   * @param keysOfThisAdapter The patterns of the keys this adapter's mapping reads
   * @param keysOfOtherParts The patterns of the keys every other mapping below
   *     <code>vanillabp</code> reads
   */
  public void rememberTheKeysEachMappingReads(
      final List<String> keysOfThisAdapter,
      final List<String> keysOfOtherParts) {

    keysThisAdapterReads = List.copyOf(keysOfThisAdapter);
    keysOtherPartsRead = List.copyOf(keysOfOtherParts);

  }

  /**
   * Ends the start where a key of this adapter stands below an id which is no Camunda 7 adapter
   * id, and no other mapping reads it there.
   *
   * @param camunda7AdapterIds The ids of the configured adapters of type <code>camunda7</code>
   * @param propertyNames Every property name the configuration knows
   * @throws IllegalStateException Naming every such key and where to write it instead
   */
  static void endTheStartOnKeysBelowOtherAdapters(
      final Collection<String> camunda7AdapterIds,
      final Iterable<String> propertyNames) {

    Camunda7KeysBelowOtherAdapters
        .endTheStartOnKeysBelowOtherAdapters(
            camunda7AdapterIds, keysThisAdapterReads, keysOtherPartsRead, propertyNames);

  }

}
