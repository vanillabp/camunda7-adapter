package io.vanillabp.camunda7.quarkus.runtime;

import java.util.Map;
import java.util.Optional;

import io.quarkus.runtime.annotations.ConfigDocMapKey;
import io.quarkus.runtime.annotations.ConfigPhase;
import io.quarkus.runtime.annotations.ConfigRoot;
import io.quarkus.runtime.annotations.StaticInitSafe;
import io.smallrye.config.ConfigMapping;

/**
 * The Camunda 7 adapter's OVERLAY of the shared <code>vanillabp.*</code> configuration
 * tree. The adapter's engine settings live at the canonical place of every adapter,
 * <code>vanillabp.adapters.&lt;id&gt;.*</code>. So this is a second RUN_TIME
 * {@code @ConfigMapping} over the same prefix. It lives next to the platform's mapping.
 * The platform dropped the blanket {@code withMappingIgnore}. Since then this overlay
 * also covers the adapter's keys when unknown keys are validated.
 * <p>
 * The keys are IDENTICAL to the Spring Boot module. On both platforms an adapter id names
 * its own datasource BY NAME (<code>data-source-name</code>). The application or the
 * runtime always provides it, VanillaBP never builds a pool. On Quarkus the name points at
 * a declared <code>quarkus.datasource.&lt;name&gt;.*</code> datasource, on Spring Boot at a
 * {@code DataSource} bean.
 * <p>
 * The set of adapter ids NEVER comes from this overlay map. It always comes from the
 * platform's core properties: {@code adapterTypes()}, filtered by the type
 * {@code camunda7}. The overlay only looks up the settings of an id that is known.
 */
@StaticInitSafe
@ConfigRoot(phase = ConfigPhase.RUN_TIME)
@ConfigMapping(prefix = "vanillabp")
public interface VanillaBpCamunda7Properties {

  /**
   * The adapter sections of the shared tree, keyed by adapter ID. Only the Camunda 7
   * engine keys are modeled here.
   *
   * @return The configured adapter sections, keyed by adapter id
   */
  @ConfigDocMapKey("adapter-id")
  Map<String, Camunda7AdapterKeys> adapters();

  /**
   * The workflow-module sections of the shared tree - only the Camunda 7 keys which are
   * resolvable per scope are modeled here: the serialization format, the tenant the module
   * is deployed into, and <code>allow-listeners</code>. Below a workflow, the
   * <code>tasks</code> section is read as well, to name a <code>serialization-format</code> or
   * an <code>allow-listeners</code> put at task level.
   *
   * @return The configured workflow-module sections, keyed by workflow module id
   */
  @ConfigDocMapKey("workflow-module-id")
  Map<String, Camunda7WorkflowModuleKeys> workflowModules();

  /**
   * The emergency exit which takes suspended process definitions out of the startup check for
   * old process versions. Set it for one start only, as the system property
   * <code>vanillabp.ignore-suspended-process-definitions</code> or as the environment variable
   * <code>VANILLABP_IGNORE_SUSPENDED_PROCESS_DEFINITIONS</code>. It is not a key of
   * <code>application.yaml</code>: a value from any other place ends the start. Only the value
   * <code>true</code> switches anything off.
   * <p>
   * The mapping holds the key only so that the check for unknown keys knows it. What the switch
   * does is decided by {@code SuspendedProcessDefinitions}, which reads the system property and
   * the environment variable itself. See decision 74 in the repository's DECISIONS.md.
   *
   * @return The value found, empty where nothing sets it
   */
  Optional<String> ignoreSuspendedProcessDefinitions();

  /**
   * Resolves whether the execution listeners somebody modelled are served, most specific first:
   * the workflow, its workflow module, the adapter. The most specific CONFIGURED value wins in
   * both directions.
   *
   * @param adapterId The adapter id
   * @param workflowModuleId The workflow module ID
   * @param bpmnProcessId The PLAIN BPMN process ID
   * @return The setting together with the key it stands in, never <code>null</code>
   */
  default io.vanillabp.camunda7.wiring.Camunda7AllowListenersResolver.Setting allowListenersFor(
      final String adapterId,
      final String workflowModuleId,
      final String bpmnProcessId) {

    final var module = workflowModuleId != null
        ? workflowModules().get(workflowModuleId)
        : null;
    final var workflow = (module != null) && (bpmnProcessId != null)
        ? module
            .workflows()
            .get(bpmnProcessId)
        : null;
    final var perWorkflow = workflow != null
        ? workflow
            .adapters()
            .get(adapterId)
        : null;
    if ((perWorkflow != null) && perWorkflow.allowListeners().isPresent()) {
      return new io.vanillabp.camunda7.wiring.Camunda7AllowListenersResolver.Setting(
          perWorkflow.allowListeners().get(), "vanillabp.workflow-modules.%s.workflows.%s.adapters.%s.%s"
              .formatted(
                  workflowModuleId, bpmnProcessId, adapterId,
                  io.vanillabp.camunda7.wiring.Camunda7Listeners.ALLOW_LISTENERS_KEY));
    }
    final var perModule = module != null
        ? module
            .adapters()
            .get(adapterId)
        : null;
    if ((perModule != null) && perModule.allowListeners().isPresent()) {
      return new io.vanillabp.camunda7.wiring.Camunda7AllowListenersResolver.Setting(
          perModule.allowListeners().get(), "vanillabp.workflow-modules.%s.adapters.%s.%s"
              .formatted(
                  workflowModuleId, adapterId,
                  io.vanillabp.camunda7.wiring.Camunda7Listeners.ALLOW_LISTENERS_KEY));
    }
    final var adapter = adapters().get(adapterId);
    if ((adapter != null) && adapter.allowListeners().orElse(Boolean.FALSE)) {
      return new io.vanillabp.camunda7.wiring.Camunda7AllowListenersResolver.Setting(
          true, io.vanillabp.camunda7.wiring.Camunda7Listeners.propertyKeyOf(adapterId));
    }
    return io.vanillabp.camunda7.wiring.Camunda7AllowListenersResolver.Setting.NOTHING_CONFIGURED;

  }

  /**
   * Every <code>allow-listeners</code> this configuration puts at TASK level, fully spelled
   * out. Nothing reads this key at that level, so each of them ends the start.
   *
   * @param adapterId The adapter id
   * @return The keys found
   */
  default java.util.List<String> allowListenersKeysAtTaskLevel(
      final String adapterId) {

    return keysAtTaskLevel(
        adapterId,
        io.vanillabp.camunda7.wiring.Camunda7Listeners.ALLOW_LISTENERS_KEY,
        keys -> keys.allowListeners().isPresent());

  }

  /**
   * Every <code>serialization-format</code> this configuration puts at TASK level, fully
   * spelled out. Nothing reads this key at that level, so each of them ends the start.
   *
   * @param adapterId The adapter id
   * @return The keys found
   */
  default java.util.List<String> serializationFormatKeysAtTaskLevel(
      final String adapterId) {

    return keysAtTaskLevel(
        adapterId,
        io.vanillabp.camunda7.sync.Camunda7SerializationFormats.SERIALIZATION_FORMAT_KEY,
        keys -> keys.serializationFormat().isPresent());

  }

  /**
   * Every key of one name this configuration puts at TASK level, fully spelled out. It is a
   * default method and not a private one, because SmallRye maps every method of the interface
   * which is not a default method.
   *
   * @param adapterId The adapter id
   * @param key The key below <code>adapters.&lt;id&gt;</code>
   * @param setsTheKey Whether a task's adapter section sets the key
   * @return The keys found
   */
  default java.util.List<String> keysAtTaskLevel(
      final String adapterId,
      final String key,
      final java.util.function.Predicate<Camunda7ScopedKeys> setsTheKey) {

    return workflowModules()
        .entrySet()
        .stream()
        .flatMap(module -> module
            .getValue()
            .workflows()
            .entrySet()
            .stream()
            .flatMap(workflow -> workflow
                .getValue()
                .tasks()
                .entrySet()
                .stream()
                .filter(task -> {
                  final var keys = task
                      .getValue()
                      .adapters()
                      .get(adapterId);
                  return (keys != null) && setsTheKey.test(keys);
                })
                .map(task -> "vanillabp.workflow-modules.%s.workflows.%s.tasks.%s.adapters.%s.%s"
                    .formatted(module.getKey(), workflow.getKey(), task.getKey(), adapterId, key))))
        .toList();

  }

  /**
   * The Camunda 7 keys of one <code>vanillabp.workflow-modules.&lt;module&gt;</code>
   * section which may override what the adapter section says.
   */
  interface Camunda7WorkflowModuleKeys {

    /**
     * The per-adapter-id overrides of this workflow module.
     *
     * @return The adapter sections of this workflow module, keyed by adapter id
     */
    @ConfigDocMapKey("adapter-id")
    Map<String, Camunda7ModuleScopedKeys> adapters();

    /**
     * The workflows of this workflow module, keyed by BPMN process ID.
     *
     * @return The workflow sections of this module, keyed by BPMN process id
     */
    @ConfigDocMapKey("bpmn-process-id")
    Map<String, Camunda7WorkflowKeys> workflows();

  }

  /**
   * The Camunda 7 keys of one workflow.
   */
  interface Camunda7WorkflowKeys {

    /**
     * The per-adapter-id overrides of this workflow.
     *
     * @return The adapter sections of this workflow, keyed by adapter id
     */
    @ConfigDocMapKey("adapter-id")
    Map<String, Camunda7ScopedKeys> adapters();

    /**
     * The tasks of this workflow. They are modelled here for one reason only. A key may be
     * set at this level although the adapter does not resolve it there. The boot has to
     * find such a key, so it can say where the key IS read. Otherwise the line would just
     * do nothing.
     *
     * @return The task sections of this workflow, keyed by task definition
     */
    @ConfigDocMapKey("task-definition")
    Map<String, Camunda7TaskKeys> tasks();

  }

  /**
   * The Camunda 7 keys of one task. This is the most specific level, and neither
   * <code>serialization-format</code> nor <code>allow-listeners</code> is resolved at it.
   */
  interface Camunda7TaskKeys {

    /**
     * The per-adapter-id overrides of this task.
     *
     * @return The adapter sections of this task, keyed by adapter id
     */
    @ConfigDocMapKey("adapter-id")
    Map<String, Camunda7ScopedKeys> adapters();

  }

  /**
   * One engine plugin of an adapter id.
   */
  interface Camunda7EnginePluginKeys {

    /**
     * The plugin's class, e.g. <code>org.camunda.xstream.ProcessEnginePlugin</code>.
     *
     * @return The class name, empty where the section names none
     */
    Optional<String> pluginClass();

    /**
     * The plugin's own properties in kebab-case. Camunda converts them to the types the
     * plugin declares.
     *
     * @return The plugin's properties, empty where it has none
     */
    @ConfigDocMapKey("property-name")
    Map<String, String> properties();

  }

  /**
   * The Camunda 7 keys which may be set per workflow module and per workflow.
   */
  interface Camunda7ScopedKeys {

    /**
     * The serialization format of nested shared values for this scope. Nothing reads it at
     * task level, so a value set there ends the start.
     *
     * @return The configured format, empty where this scope says nothing
     */
    Optional<String> serializationFormat();

    /**
     * Whether the execution listeners somebody modelled are served by
     * <code>@WorkflowTask</code> methods, for this scope. It is empty, not <code>false</code>,
     * where nothing is configured. That lets a workflow module switch OFF what the adapter
     * switched on. Nothing reads it at task level, so a value set there ends the start.
     *
     * @return The configured answer, empty where this scope says nothing
     */
    Optional<Boolean> allowListeners();

  }

  /**
   * The Camunda 7 keys of one workflow module's adapter section. These are the scoped keys
   * every level has, plus the tenant. Only a workflow module may override the tenant. The
   * reason: a tenant id belongs to the deployment, and this adapter makes one deployment
   * per workflow module.
   */
  interface Camunda7ModuleScopedKeys extends Camunda7ScopedKeys {

    /**
     * The Camunda tenant this workflow module is deployed into, overriding the name the
     * adapter section gives every module of this application.
     *
     * @return The configured tenant, empty where the adapter section decides
     */
    Optional<String> tenantId();

  }

  /**
   * The Camunda 7 engine keys of one <code>vanillabp.adapters.&lt;id&gt;</code>
   * section.
   */
  interface Camunda7AdapterKeys {

    /**
     * Whether the engine schema is created or upgraded on boot. It takes the engine's
     * values, e.g. <code>true</code>, <code>false</code>, <code>create-drop</code>. The
     * default is <code>true</code>.
     *
     * @return The configured value, empty for the default
     */
    Optional<String> databaseSchemaUpdate();

    /**
     * The default history time to live for the whole engine. Camunda 7.24 rejects
     * deployments of processes without one. It takes an ISO-8601 duration of whole days, and
     * the default is <code>P180D</code>. A process may override it through
     * <code>camunda:historyTimeToLive</code>.
     *
     * @return The configured duration, empty for the default
     */
    Optional<String> historyTimeToLive();

    /**
     * How much history the engine writes: <code>none</code>, <code>activity</code>,
     * <code>audit</code>, <code>full</code>, <code>auto</code> or the name of a level an engine
     * plugin adds. The default is <code>full</code>, the same as on Spring Boot. The engine
     * stores the level in the database on its first start, and a later start with another
     * level fails. See {@code Camunda7HistoryLevel}.
     *
     * @return The configured level, empty for the default
     */
    Optional<String> historyLevel();

    /**
     * How the engine makes its ids: <code>uuid</code> or <code>db</code>. The default is
     * <code>uuid</code>, the same as on Spring Boot. See {@code Camunda7IdGenerator}.
     *
     * @return The configured id generator, empty for the default
     */
    Optional<String> idGenerator();

    /**
     * OPTIONAL name of a declared Quarkus datasource
     * (<code>quarkus.datasource.&lt;name&gt;.*</code>) which this adapter id's embedded
     * engine runs on. Without it the engine shares the application's default datasource.
     * That is the embedded-engine guarantee: engine commands join the caller's JTA
     * transaction. With it the engine runs on its own schema. Engines which run side by
     * side for a migration need that. Starting a workflow then uses VanillaBP's two-phase
     * pattern (see the README's transaction caveat). The reserved value <code>default</code>
     * and Quarkus' own name <code>&lt;default&gt;</code> both name the default datasource.
     *
     * @return The configured datasource name, empty for the application's default one
     */
    Optional<String> dataSourceName();

    /**
     * OPTIONAL prefix of the engine's database tables (engine setting
     * <code>databaseTablePrefix</code>). With it two adapter ids share ONE datasource and
     * still run separate engines. This is the side-by-side migration setup on a single
     * database. The tables of the prefix have to exist before the application starts. And
     * <code>database-schema-update</code> has to be <code>false</code>, because Camunda's
     * schema management ignores the prefix. It would create a set of unprefixed
     * <code>ACT_*</code> tables instead (see {@code Camunda7TablePrefixSchema}).
     *
     * @return The configured prefix, empty where the engine uses the plain table names
     */
    Optional<String> tablePrefix();

    /**
     * OPTIONAL serialization format for a shared value which has no variable type in the
     * engine, e.g. <code>application/json</code> (the SPIN JSON dataformat) or
     * <code>application/xstream</code> (camunda-xstream). It is applied to the engine's
     * <code>defaultSerializationFormat</code> and to the variables VanillaBP writes. A
     * workflow module or a workflow may override it (see
     * {@link VanillaBpCamunda7Properties#workflowModules()}). The matching dataformat is a
     * dependency of the application.
     *
     * @return The configured format, empty where the engine's own default applies
     */
    Optional<String> serializationFormat();

    /**
     * OPTIONAL Camunda engine plugins of this adapter id. Each is a named section which
     * names a class and carries its own properties. Camunda applies them, exactly like the
     * <code>&lt;property&gt;</code> elements of a <code>bpm-platform.xml</code>. This is how
     * a serialization dataformat reaches the embedded engine.
     *
     * @return The configured plugin sections, empty where there are none
     */
    @ConfigDocMapKey("plugin-name")
    Map<String, Camunda7EnginePluginKeys> enginePlugins();

    /**
     * OPTIONAL name of the Camunda tenant a workflow module is deployed to under the
     * name-clash-avoidance mode <code>by-adapter</code>. Without it the workflow module ID
     * names the tenant, as in VanillaBP 1.
     *
     * @return The configured tenant, empty where the workflow module id names it
     */
    Optional<String> tenantId();

    /**
     * OPTIONAL acknowledgement that the application's identifiers are unique across all
     * of its workflow modules - it silences the WARN logged while the
     * name-clash-avoidance mode <code>none</code> applies (the default mode of this adapter
     * is <code>by-adapter</code>). Default <code>false</code>.
     *
     * @return The configured acknowledgement, empty for <code>false</code>
     */
    Optional<Boolean> acceptUnscopedIdentifiers();

    /**
     * OPTIONAL: whether the execution listeners somebody MODELLED are served by
     * <code>@WorkflowTask</code> methods. This is the adapter level, the base of a resolution
     * over three levels (workflow &gt; workflow-module &gt; adapter). The default is
     * <code>false</code>. See {@link io.vanillabp.camunda7.wiring.Camunda7AllowListenersResolver}.
     *
     * @return The configured answer, empty for <code>false</code>
     */
    Optional<Boolean> allowListeners();

    /**
     * OPTIONAL: the job executor waits until the next job is due, and does not poll every
     * 5 to 60 seconds. A transaction which writes a job wakes it. The default is
     * <code>false</code>. See {@code Camunda7JobExecutorSleep}.
     *
     * @return The configured answer, empty for <code>false</code>
     */
    Optional<Boolean> sleepUntilSomethingIsDue();

    /**
     * OPTIONAL: whether the engine's metrics reporter writes its counters to the database
     * every 900 seconds. If unset, it is the opposite of {@link #sleepUntilSomethingIsDue()}.
     * So an engine which may sleep is not woken by its own metrics.
     *
     * @return The configured answer, empty to follow the setting above
     */
    Optional<Boolean> dbMetricsReporting();

    /**
     * OPTIONAL: whether the engine evaluates decisions with its older FEEL implementation,
     * which needs no FEEL engine library. An application which runs the Operaton adapter next
     * to this one needs it. The default is <code>false</code>. See
     * {@code Camunda7DmnFeelLegacyBehavior}.
     *
     * @return The configured answer, empty for <code>false</code>
     */
    Optional<Boolean> dmnFeelLegacyBehavior();

    /**
     * OPTIONAL: whether an engine plugin of the application may change a setting which the
     * adapter sets itself. Then each change gets a WARN, and the start goes on. The default
     * is <code>false</code>, which ends the start. See {@code Camunda7AdapterSettingsGuard}.
     *
     * @return The configured answer, empty for <code>false</code>
     */
    Optional<Boolean> allowPluginsToChangeAdapterSettings();

    /**
     * OPTIONAL: the thread pool of the job executor, and how it fetches, locks and orders jobs.
     * Every default is what the adapter did before these keys existed. See
     * {@code Camunda7JobExecutorProperties}.
     *
     * @return The keys below <code>job-executor</code>
     */
    Camunda7JobExecutorKeys jobExecutor();

    /**
     * OPTIONAL: when the engine deletes the history whose time to live is over. Without a window
     * it never does. See {@code Camunda7HistoryCleanupProperties}.
     *
     * @return The keys below <code>history-cleanup</code>
     */
    Camunda7HistoryCleanupKeys historyCleanup();

  }

  /**
   * The keys of one <code>vanillabp.adapters.&lt;id&gt;.history-cleanup</code> section. They are the
   * same as on Spring Boot, and nothing is set by default.
   */
  interface Camunda7HistoryCleanupKeys {

    /**
     * The time of day the cleanup starts at, as <code>HH:mm</code>. Write it in quotes, because
     * YAML reads <code>22:00</code> as a number.
     *
     * @return The time as written, empty where it is not set
     */
    Optional<String> windowStart();

    /**
     * The time of day the cleanup stops at, as <code>HH:mm</code>. An end which is not later than
     * the start is on the next day.
     *
     * @return The time as written, empty where it is not set
     */
    Optional<String> windowEnd();

    /**
     * How many jobs share the work, 1 to 8. The engine uses 1 where it is not set.
     *
     * @return The configured number, empty where it is not set
     */
    Optional<Integer> degreeOfParallelism();

  }

  /**
   * The keys of one <code>vanillabp.adapters.&lt;id&gt;.job-executor</code> section. They are the
   * same as on Spring Boot. Each one is empty where the default applies. The defaults are in
   * {@code Camunda7JobExecutorProperties}. Times are ISO-8601 durations, read as text so that a
   * bare number can end the start.
   */
  interface Camunda7JobExecutorKeys {

    /**
     * The threads the pool keeps even when they have nothing to do. The default is 3.
     *
     * @return The configured number, empty for the default
     */
    Optional<Integer> corePoolSize();

    /**
     * The most threads the pool runs at once. The default is 10.
     *
     * @return The configured number, empty for the default
     */
    Optional<Integer> maxPoolSize();

    /**
     * How many acquired jobs wait for a free thread. The default is 3, as the engine builds it.
     *
     * @return The configured number, empty for the default
     */
    Optional<Integer> queueCapacity();

    /**
     * How many jobs one acquisition cycle fetches from one engine. The default is 3.
     *
     * @return The configured number, empty for the default
     */
    Optional<Integer> maxJobsPerAcquisition();

    /**
     * How long a node holds the lock of a job it fetched, as an ISO-8601 duration. The default is
     * PT5M.
     * It is read as text, because Quarkus would take a bare number as seconds without a word. The
     * adapter refuses a bare number instead, see {@code Camunda7JobExecutorSettings}.
     *
     * @return The duration as written, empty for the default
     */
    Optional<String> lockTime();

    /**
     * How long an idle job executor waits before it polls again, at first, as an ISO-8601
     * duration. The default is PT5S.
     * It is read as text, because Quarkus would take a bare number as seconds without a word. The
     * adapter refuses a bare number instead, see {@code Camunda7JobExecutorSettings}.
     *
     * @return The duration as written, empty for the default
     */
    Optional<String> waitTime();

    /**
     * The longest wait of an idle job executor between two polls, as an ISO-8601 duration. The
     * default is PT1M.
     * It is read as text, because Quarkus would take a bare number as seconds without a word. The
     * adapter refuses a bare number instead, see {@code Camunda7JobExecutorSettings}.
     *
     * @return The duration as written, empty for the default
     */
    Optional<String> maxWait();

    /**
     * By how much the wait and the backoff grow from one cycle to the next. The default is 2.
     *
     * @return The configured factor, empty for the default
     */
    Optional<Float> waitIncreaseFactor();

    /**
     * How long the job executor waits after it lost a job to the lock of another node, at first.
     * It is an ISO-8601 duration. The default is PT0S, which means no backoff.
     * It is read as text, because Quarkus would take a bare number as seconds without a word. The
     * adapter refuses a bare number instead, see {@code Camunda7JobExecutorSettings}.
     *
     * @return The duration as written, empty for the default
     */
    Optional<String> backoffTime();

    /**
     * The longest wait after lost locks, as an ISO-8601 duration. The default is PT0S.
     * It is read as text, because Quarkus would take a bare number as seconds without a word. The
     * adapter refuses a bare number instead, see {@code Camunda7JobExecutorSettings}.
     *
     * @return The duration as written, empty for the default
     */
    Optional<String> maxBackoff();

    /**
     * After how many cycles without a lost lock the backoff gets shorter again. The default is
     * 100.
     *
     * @return The configured number, empty for the default
     */
    Optional<Integer> backoffDecreaseThreshold();

    /**
     * Whether jobs with a higher priority are fetched first. The default is <code>false</code>.
     *
     * @return The configured answer, empty for the default
     */
    Optional<Boolean> acquireByPriority();

    /**
     * Whether timer jobs are fetched before other jobs. The default is <code>false</code>.
     *
     * @return The configured answer, empty for the default
     */
    Optional<Boolean> preferTimerJobs();

    /**
     * The lowest priority this engine fetches, only together with
     * <code>acquire-by-priority</code>. There is no lower bound by default.
     *
     * @return The configured priority, empty for no bound
     */
    Optional<Long> priorityRangeMin();

    /**
     * The highest priority this engine fetches, only together with
     * <code>acquire-by-priority</code>. There is no upper bound by default.
     *
     * @return The configured priority, empty for no bound
     */
    Optional<Long> priorityRangeMax();

  }

}
