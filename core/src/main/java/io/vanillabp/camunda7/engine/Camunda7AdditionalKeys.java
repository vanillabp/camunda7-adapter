package io.vanillabp.camunda7.engine;

import java.util.List;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.jobexecutor.JobExecutor;

/**
 * Keys below <code>vanillabp.adapters.&lt;id&gt;.*</code> which come from outside this adapter,
 * written for the forks of Camunda 7. The adapter for such a fork, the Operaton adapter for
 * instance, gets most of its code by a sync, and every line it adds to a synced file comes back
 * as a merge conflict. With
 * this interface a fork puts a key of its own into a file of its own: one class which implements
 * it, and one line in <code>META-INF/services</code> which names that class.
 * <p>
 * The adapter finds every implementation with {@link java.util.ServiceLoader}, on Spring Boot and
 * on Quarkus. For each Camunda 7 adapter id it then
 * <ol>
 * <li>reads each key of {@link #keys()} as text and checks that it has the declared type,</li>
 * <li>asks {@link #validate} for further problems, which join the one message that ends the start
 * because of the job executor settings,</li>
 * <li>calls {@link #applyTo} while it builds the engine, after the job executor keys of the adapter
 * were applied and before the engine plugins of the application run.</li>
 * </ol>
 * The check for keys nobody reads knows the declared keys on both platforms. A key next to them
 * which no implementation declares still ends the start.
 * <p>
 * A key may name the old keys it replaces, of the engine's Spring Boot starter and of its Quarkus
 * extension. The start ends where the configuration still has such an old key, and the message
 * names the new key. See {@link Camunda7AdditionalKey#replacesStarterKey}.
 * <p>
 * An implementation needs no Spring and no Quarkus. It keeps no state, because it is shared by
 * every adapter id. See decision 72 in the repository's DECISIONS.md, and the section "Forks" of
 * CONTRIBUTING.md for a complete example.
 */
public interface Camunda7AdditionalKeys {

  /**
   * The keys this implementation reads. Each name is written below
   * <code>vanillabp.adapters.&lt;id&gt;.</code>, for example
   * <code>job-executor.acquire-with-skip-locked</code> for a key of the job executor or
   * <code>expression-hardening</code> for a key next to <code>table-prefix</code>.
   *
   * @return The keys, never <code>null</code>
   */
  List<Camunda7AdditionalKey> keys();

  /**
   * Checks the values beyond their type, for example a number which has to be positive. The type
   * of every key was checked before, so a value read here can be trusted to parse. Write each
   * problem as a sentence which names the key with {@link Camunda7AdditionalSettings#keyOf} and
   * says what to write instead.
   *
   * @param settings The values of one adapter id
   * @param problems Where to add a problem, in the order the developer should read them
   */
  default void validate(
      final Camunda7AdditionalSettings settings,
      final List<String> problems) {

  }

  /**
   * Hands the values to the engine which is about to be built. A key which is not set should leave
   * the engine's default alone, or set the default this implementation documents.
   *
   * @param settings The values of one adapter id, checked by {@link #validate}
   * @param configuration The engine configuration, before the engine is built
   * @param jobExecutor The job executor the engine will use
   */
  void applyTo(
      Camunda7AdditionalSettings settings,
      ProcessEngineConfigurationImpl configuration,
      JobExecutor jobExecutor);

}
