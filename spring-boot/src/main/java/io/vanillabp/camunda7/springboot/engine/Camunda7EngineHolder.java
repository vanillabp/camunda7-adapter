package io.vanillabp.camunda7.springboot.engine;

import javax.sql.DataSource;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.RepositoryService;
import org.camunda.bpm.engine.RuntimeService;
import org.camunda.bpm.engine.spring.SpringProcessEngineConfiguration;
import org.camunda.bpm.engine.spring.components.jobexecutor.SpringJobExecutor;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;

import io.vanillabp.camunda7.deployment.Camunda7WorkflowProcessingLifecycle;
import io.vanillabp.camunda7.engine.Camunda7EngineProperties;
import io.vanillabp.camunda7.engine.Camunda7JobExecutorLifecycle;
import io.vanillabp.camunda7.wiring.Camunda7TaskRegistry;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskInvoker;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

/**
 * Owns ONE embedded Camunda 7 engine per configured adapter id, with its complete
 * lifecycle. The engine is named <code>vanillabp-camunda7-&lt;id&gt;</code>.
 * <ul>
 *   <li><b>Datasource:</b> by default the engine shares the application's
 *       {@link DataSource} and {@link PlatformTransactionManager}. That is the whole
 *       point of the embedded adapter: engine state commits or rolls back together with
 *       the business data. If <code>vanillabp.adapters.&lt;id&gt;.data-source-name</code>
 *       is configured, the engine runs on the {@link DataSource} BEAN of that name
 *       instead, which the application provides. Without that key a bean named
 *       <code>camundaBpmDataSource</code> takes the place of the default datasource, as
 *       in version 1 (see {@link Camunda7EngineDatabase}, and see decision 60 in the
 *       repository's DECISIONS.md). Setting up datasources is NOT
 *       VanillaBP's job, on purpose. The adapter never builds its own pool. A named
 *       datasource is needed when two engines run side by side for a migration, because
 *       two embedded engines must never share one schema. Engine commands on such a
 *       named datasource run on a {@link DataSourceTransactionManager} of the adapter's
 *       own. They do not join the caller's transaction. See the two-phase notes on
 *       {@code Camunda7ProcessService}. A <code>data-source-name</code> which names the
 *       application's default datasource by its bean name is no datasource of its own.
 *       The engine runs on it as with the value <code>default</code>, because it is the
 *       same instance.</li>
 *   <li><b>Job executor:</b> the usual Spring way, a {@link SpringJobExecutor} on a
 *       {@link ThreadPoolTaskExecutor} of its own. The thread names contain the adapter
 *       id. The keys below <code>job-executor</code> size the pool (3 core threads, 10 at
 *       most and a queue of 3 by default) and say how jobs are fetched. The engine's default, the {@code DefaultJobExecutor}, would run raw,
 *       unmanaged threads. Activation is DEFERRED. The engine is built with
 *       {@code jobExecutorActivate=false}. The deployment pipeline's
 *       {@code startWorkflowProcessing} starts the executor once the first workflow
 *       module starts. The shared {@link Camunda7JobExecutorLifecycle} counts the
 *       modules. The executor always stops on {@link #close()}, before the engine
 *       closes. Where <code>sleep-until-something-is-due</code> is configured, it is a
 *       {@link Camunda7SleepingSpringJobExecutor} instead. Its acquisition waits for the
 *       next due date and does not poll.</li>
 * </ul>
 */
@Slf4j
// see decision 4 in the repository's DECISIONS.md
@SuppressWarnings("LombokGetterMayBeUsed")
public class Camunda7EngineHolder implements Camunda7WorkflowProcessingLifecycle, ApplicationContextAware, InitializingBean, AutoCloseable {

  /**
   * The settings the adapter sets on Spring Boot only, which a plugin of the application may
   * not change without the key. The application context has no getter, so its field is read.
   */
  static final java.util.List<io.vanillabp.camunda7.engine.Camunda7AdapterSettingsGuard.Setting> SETTINGS_ONLY_SPRING_BOOT_HAS = java.util.List
      .of(
          io.vanillabp.camunda7.engine.Camunda7AdapterSettingsGuard.Setting
              .value(
                  "applicationContext",
                  io.vanillabp.camunda7.engine.Camunda7AdapterSettingsGuard
                      .fieldOf(SpringProcessEngineConfiguration.class, "applicationContext")),
          io.vanillabp.camunda7.engine.Camunda7AdapterSettingsGuard.Setting
              .value(
                  "transactionManager",
                  configuration -> ((SpringProcessEngineConfiguration) configuration).getTransactionManager()));

  private final String adapterId;

  /**
   * The task connectables of this engine. The deployment service registers them during
   * wireBpmn, and the engine's EL resolver looks them up.
   */
  @Getter
  private final Camunda7TaskRegistry taskRegistry = new Camunda7TaskRegistry();

  private final WorkflowTaskInvoker workflowTaskInvoker;

  private final Camunda7EngineProperties properties;

  /**
   * The application's default datasource, asked for only where the engine needs it.
   */
  private final java.util.function.Supplier<DataSource> applicationDataSource;

  /**
   * The application's transaction manager, asked for the same way.
   */
  private final java.util.function.Supplier<PlatformTransactionManager> applicationTransactionManager;

  /**
   * Whether the engine runs on a datasource which is not the application's default one. It
   * follows the datasource the engine really gets, not the key alone. A bean
   * <code>camundaBpmDataSource</code> makes it true without any key (see decision 60 in the
   * repository's DECISIONS.md). It is known once {@link #afterPropertiesSet()} chose the
   * datasource.
   */
  private boolean ownDataSource;

  /**
   * What makes this engine a different one from the engine of another adapter id: the
   * datasource it really runs on and its table prefix. It is built from the datasource the
   * engine gets, not from the key. An id without <code>data-source-name</code> may run on
   * a bean <code>camundaBpmDataSource</code>, and an id may name the application's default
   * datasource by its bean name. Both share a database with another id without the key
   * saying so. It is known once {@link #afterPropertiesSet()} chose the datasource.
   */
  private io.vanillabp.camunda7.engine.Camunda7InstanceIdentity instanceIdentity;

  /**
   * {@code SpringProcessEngineConfiguration} needs it to resolve Spring beans in scripts, and in
   * expressions where the application asked for it. A named datasource bean is resolved through
   * it, too. It is injected
   * through {@link ApplicationContextAware}. The engine is built in
   * {@link #afterPropertiesSet()}, once the context is available.
   */
  private ApplicationContext applicationContext;

  private ProcessEngine processEngine;

  private SpringJobExecutor jobExecutor;

  /**
   * The executor lifecycle which counts references, shared with the Quarkus module. The
   * executor belongs to the whole engine, while start and stop arrive per workflow module.
   */
  private Camunda7JobExecutorLifecycle jobExecutorLifecycle;

  private ThreadPoolTaskExecutor taskExecutor;

  private volatile boolean closed = false;

  /**
   * The core's entry point for workflows the engine starts on its own (timer, signal or
   * conditional start events). May be <code>null</code>. Then the engine attaches no start
   * listener, and such processes never get a workflow aggregate.
   */
  private io.vanillabp.integration.adapter.spi.workflowstart.BpmsInitiatedStartInvoker bpmsInitiatedStartInvoker;

  /**
   * The core's entry point for workflows which ended. May be <code>null</code>. Then the
   * engine attaches no end listener.
   */
  private final io.vanillabp.integration.adapter.spi.workflowend.WorkflowEndedInvoker workflowEndedInvoker;

  /**
   * There is only ONE constructor, on purpose, and it takes every invoker the core offers.
   * The same rule holds on Quarkus. A convenience constructor, or a setter called later,
   * leaves an invoker at <code>null</code>. That switches a feature off without a word. The
   * engine attaches no end listener, the application boots without a warning, and a
   * <code>&#64;WorkflowEnded</code> method is never called.
   * <p>
   * The engine itself is built in {@link #afterPropertiesSet()}.
   *
   * @param adapterId The adapter id
   * @param properties The adapter id's engine settings
   * @param applicationDataSource The application's default datasource, asked for only
   *        where it is needed
   * @param applicationTransactionManager The application's transaction manager, asked
   *        for only where it is needed. An id which names the application's default
   *        datasource by its bean name needs it as well
   * @param workflowTaskInvoker The core's entry point for BPMN tasks
   * @param bpmsInitiatedStartInvoker The core's entry point for workflows the engine
   *        starts on its own (may be <code>null</code> if the core provides none)
   * @param workflowEndedInvoker The core's entry point for workflows which ended (may
   *        be <code>null</code> if the core provides none)
   */
  public Camunda7EngineHolder(
      final String adapterId,
      final Camunda7EngineProperties properties,
      final java.util.function.Supplier<DataSource> applicationDataSource,
      final java.util.function.Supplier<PlatformTransactionManager> applicationTransactionManager,
      final WorkflowTaskInvoker workflowTaskInvoker,
      final io.vanillabp.integration.adapter.spi.workflowstart.BpmsInitiatedStartInvoker bpmsInitiatedStartInvoker,
      final io.vanillabp.integration.adapter.spi.workflowend.WorkflowEndedInvoker workflowEndedInvoker) {

    this.adapterId = adapterId;
    this.workflowTaskInvoker = workflowTaskInvoker;
    this.bpmsInitiatedStartInvoker = bpmsInitiatedStartInvoker;
    this.workflowEndedInvoker = workflowEndedInvoker;
    this.properties = properties;
    this.applicationDataSource = applicationDataSource;
    this.applicationTransactionManager = applicationTransactionManager;

  }

  /**
   * Builds the listener attached to every start event of a process. It is
   * <code>null</code> where the core's entry point was not handed over (tests).
   *
   * @return The factory or <code>null</code>
   */
  private java.util.function.Function<io.vanillabp.spi.service.BpmsStartTrigger.Kind, org.camunda.bpm.engine.delegate.ExecutionListener> startListenerFactory() {

    if (bpmsInitiatedStartInvoker == null) {
      return null;
    }
    return kind -> new io.vanillabp.camunda7.wiring.Camunda7BpmsInitiatedStartListener(
        bpmsInitiatedStartInvoker, taskRegistry, kind, taskRegistry::isClaimedByAWorkflowService);

  }

  /**
   * Whether this engine reports the end of a workflow. It does when the core handed over
   * its invoker. False means that every <code>&#64;WorkflowEnded</code> method of a process
   * deployed here stays silent. The deployment service says so, so the application is
   * not left waiting.
   *
   * @return Whether the end listener was attached
   */
  public boolean deliversWorkflowEnded() {

    return workflowEndedInvoker != null;

  }

  /**
   * Whether the application asked to be told about the end of workflows of the
   * process definition the engine is parsing. The wiring already registered which
   * workflow module and plain process id the definition key belongs to.
   *
   * @param tenantId The tenant of the deployment (may be <code>null</code>)
   * @param processDefinitionKey The process definition key the engine parses
   * @return Whether an end listener has to be attached
   */
  private boolean workflowEndedHandlerExists(
      final String tenantId,
      final String processDefinitionKey) {

    final var workflowModuleId = taskRegistry.resolveWorkflowModuleId(tenantId, processDefinitionKey);
    if (workflowModuleId == null) {
      return false;
    }
    return workflowEndedInvoker
        .workflowEndedHandlerExists(
            workflowModuleId,
            taskRegistry.plainBpmnProcessId(workflowModuleId, processDefinitionKey));

  }

  /**
   * The class of the Spring bean of a name. The engine asks the application context exactly
   * this way where the expressions reach the beans, and it does so before it asks VanillaBP. So
   * a bean found here hides a task definition of the same name. Where the expressions do not
   * reach the beans, a model which names one is refused.
   *
   * @param name The EL name
   * @return The class of the bean, empty where the context has no bean of that name
   */
  public java.util.Optional<Class<?>> classOfTheBeanNamed(
      final String name) {

    if ((applicationContext == null) || !applicationContext.containsBean(name)) {
      return java.util.Optional.empty();
    }
    // asked without creating the bean. A bean whose type cannot be told without creating
    // it is still a bean the engine would use
    final Class<?> type = applicationContext.getType(name, false);
    return java.util.Optional.of(type != null
        ? type
        : Object.class);

  }

  @Override
  public void setApplicationContext(
      final ApplicationContext applicationContext) {

    this.applicationContext = applicationContext;

  }

  @Override
  public void afterPropertiesSet() {

    final DataSource dataSource;
    final PlatformTransactionManager transactionManager;
    if (properties.usesSeparateDataSource() && isTheApplicationsDefaultDataSource(resolveNamedDataSource())) {
      // the key names the application's default datasource by its bean name. It is the
      // same instance as under 'default', so the engine behaves as under 'default'. A
      // datasource of its own would make the engine leave the caller's transaction and
      // deduplicate deliveries, both without need
      dataSource = resolveNamedDataSource();
      transactionManager = applicationTransactionManager.get();
      log.info(
          "Camunda7[{}]: the datasource bean '{}' ('vanillabp.adapters.{}.data-source-name') is the "
              + "application's default datasource. The engine runs on it as with the value 'default', with "
              + "the application's transaction manager. Engine and business data commit together.",
          adapterId,
          properties.getDataSourceName(),
          adapterId);
      ownDataSource = false;
    } else if (properties.usesSeparateDataSource()) {
      dataSource = resolveNamedDataSource();
      // engine commands on the named datasource run on a transaction manager of the
      // adapter's own. They cannot join the caller's transaction. That is why such
      // adapter ids start workflows in two phases
      transactionManager = new DataSourceTransactionManager(dataSource);
      log.info(
          "Camunda7[{}]: using the application-provided datasource bean '{}' - the engine does not "
              + "join the application's transactions; starting workflows uses the two-phase pattern",
          adapterId,
          properties.getDataSourceName());
      ownDataSource = true;
    } else {
      // a bean camundaBpmDataSource still counts, as in version 1
      final var database = Camunda7EngineDatabase.choose(
          adapterId, applicationContext, applicationDataSource, applicationTransactionManager);
      dataSource = database.dataSource();
      transactionManager = database.transactionManager();
      ownDataSource = database.ownDataSource();
    }
    // every listener building an invocation context has to know whose transaction it
    // delivers in, and the datasource this engine really runs on is what decides it
    this.taskRegistry.setEngineRunsOnItsOwnDataSource(ownDataSource);
    this.instanceIdentity = new io.vanillabp.camunda7.engine.Camunda7InstanceIdentity(
        nameOfTheDataSource(dataSource), properties.getTablePrefix());

    // an adapter id which runs on a table prefix needs its tables to exist. Camunda's
    // schema management ignores the prefix and would create a set of unprefixed ACT_*
    // tables here. We ask BEFORE the engine is built, so those tables are never written.
    // The message names the datasource the engine really got, camundaBpmDataSource included
    io.vanillabp.camunda7.engine.Camunda7TablePrefixSchema.validate(adapterId, properties, dataSource,
        instanceIdentity.dataSourceName());

    // the keys of the job executor and 'history-time-to-live' are checked before the thread
    // pool exists, so a wrong value ends the start before any thread is made
    final var jobExecutorSettings = properties.getJobExecutor();
    // the keys a fork adds in files of its own are checked in the same pass, so their problems
    // join the same message. See decision 72 in the repository's DECISIONS.md
    final var additionalSettings = Camunda7SpringAdditionalKeys.read(adapterId, applicationContext);
    io.vanillabp.camunda7.engine.Camunda7JobExecutorSettings.validate(adapterId, properties, additionalSettings);
    io.vanillabp.camunda7.engine.Camunda7JobExecutorSettings
        .connectionPoolWarning(adapterId, jobExecutorSettings, Camunda7ConnectionPoolSize.of(dataSource))
        .ifPresent(log::warn);

    // the usual Spring job executor: SpringJobExecutor on a managed thread pool. The
    // engine's default DefaultJobExecutor runs raw threads and starts with the engine
    this.taskExecutor = new ThreadPoolTaskExecutor();
    this.taskExecutor.setThreadNamePrefix("vanillabp-camunda7-%s-jobs-".formatted(adapterId));
    this.taskExecutor.setCorePoolSize(jobExecutorSettings.getCorePoolSize());
    this.taskExecutor.setMaxPoolSize(jobExecutorSettings.getMaxPoolSize());
    this.taskExecutor.setQueueCapacity(jobExecutorSettings.getQueueCapacity());
    this.taskExecutor.initialize();
    // an adapter id which may let its engine sleep needs the acquisition loop which asks
    // for the next due date. The executor itself installs that loop
    this.jobExecutor = properties.sleepsUntilSomethingIsDue()
        ? new Camunda7SleepingSpringJobExecutor(adapterId)
        : new SpringJobExecutor();
    this.jobExecutor.setTaskExecutor(this.taskExecutor);

    final var configuration = new SpringProcessEngineConfiguration();
    configuration.setApplicationContext(applicationContext);
    // the engine loads the classes a model names (camunda:class, Java-serialized values,
    // scripts) through this class loader first. Without it the engine falls back to the
    // class loader of the calling thread, which does not see the application's classes under
    // Spring DevTools or on a thread the application did not start. Version 1 did the same
    configuration.setClassLoader(applicationContext.getClassLoader());
    // VanillaBP task wiring: a top-level EL name which no process variable answers reaches a
    // @WorkflowTask method. A Spring bean answers before it only where the application asked
    // for it. The parse listener sets transaction boundaries like a remote BPMS has them
    // (async before/after)
    configuration.setExpressionManager(new Camunda7SpringExpressionManager(
        applicationContext, properties.isBeansInExpressions(), taskRegistry, workflowTaskInvoker));
    final var parseListener = new io.vanillabp.camunda7.wiring.Camunda7AsyncBpmnParseListener(
        new io.vanillabp.camunda7.wiring.Camunda7TaskCancellationListener(
            workflowTaskInvoker, taskRegistry), new io.vanillabp.camunda7.wiring.Camunda7UserTaskEventListener(
                workflowTaskInvoker, taskRegistry), startListenerFactory());
    if (workflowEndedInvoker != null) {
      parseListener.setWorkflowEnded(
          new io.vanillabp.camunda7.wiring.Camunda7WorkflowEndedListener(workflowEndedInvoker, taskRegistry),
          (
              tenantId,
              processDefinitionKey) -> workflowEndedHandlerExists(tenantId, processDefinitionKey));
    }
    configuration.setCustomPreBPMNParseListeners(new java.util.ArrayList<>(java.util.List.of(parseListener)));
    // the flags which the parse listener sets on a compensation handler count only with this
    io.vanillabp.camunda7.wiring.Camunda7CompensationHandlerJobs.applyTo(configuration, taskRegistry);
    configuration.setProcessEngineName("vanillabp-camunda7-%s".formatted(adapterId));
    configuration.setDataSource(dataSource);
    configuration.setTransactionManager(transactionManager);
    configuration.setDatabaseSchemaUpdate(properties.getDatabaseSchemaUpdate());
    configuration.setJobExecutor(this.jobExecutor);
    // activation waits for startWorkflowProcessing (see class comment)
    configuration.setJobExecutorActivate(false);
    // the job executor fetches only the jobs of deployments registered with this engine, as
    // in version 1. During a rolling update a node with the old code then leaves the jobs of
    // a newer version alone. The deployment service registers every version this
    // application deployed before, so workflows on older versions keep running. See
    // decision 59 in the repository's DECISIONS.md
    configuration.setJobExecutorDeploymentAware(true);
    // Camunda 7.24 rejects deployments of processes without a history-time-to-live.
    // A default for the whole engine means that BPMN models need not declare it one by
    // one. A process may still override it through camunda:historyTimeToLive. The key was
    // checked with the job executor's keys above. The engine reads only whole days written as
    // P<n>D, so a value such as PT48H reaches it as P2D
    configuration
        .setHistoryTimeToLive(io.vanillabp.camunda7.engine.Camunda7HistoryTimeToLive
            .forTheEngine(properties.getHistoryTimeToLive()));
    // the time to live only says from when on history may go. The engine deletes it in a job,
    // and it creates that job only where a window is configured
    io.vanillabp.camunda7.engine.Camunda7HistoryCleanup.applyTo(configuration, properties.getHistoryCleanup());
    // nested values shared by a workflow aggregate become object variables. The
    // application chooses the format they are stored in. It is configured once at the
    // adapter and applied to the engine here, so nobody has to touch the engine
    // configuration for it. A workflow or a workflow module may override the format for
    // the variables VanillaBP writes itself
    if ((properties.getSerializationFormat() != null) && !properties.getSerializationFormat().isBlank()) {
      configuration.setDefaultSerializationFormat(properties.getSerializationFormat());
    }
    // a table prefix of its own makes two adapter ids distinct engines on ONE
    // datasource. That is the side-by-side migration setup on a single database. The
    // tables of the prefix exist, because Camunda7TablePrefixSchema checked that above
    if ((properties.getTablePrefix() != null) && !properties.getTablePrefix().isBlank()) {
      configuration.setDatabaseTablePrefix(properties.getTablePrefix());
    }

    // the engine plugins. This is how a serialization dataformat (camunda-xstream, SPIN)
    // reaches an embedded engine. There are two ways in. One is the configuration per
    // adapter id ('vanillabp.adapters.<id>.engine-plugins'), whose properties Camunda
    // applies itself. The other is a bean. That suits a plugin which configures itself
    // from the application's properties, and it applies to every engine this adapter
    // builds
    final var plugins = new java.util.LinkedList<org.camunda.bpm.engine.impl.cfg.ProcessEnginePlugin>(
        io.vanillabp.camunda7.engine.Camunda7EnginePlugins
            .of(adapterId, properties.getEnginePlugins()));
    plugins
        .addAll(
            applicationContext
                .getBeanProvider(org.camunda.bpm.engine.impl.cfg.ProcessEnginePlugin.class)
                .orderedStream()
                .toList());
    if (!plugins.isEmpty()) {
      configuration
          .getProcessEnginePlugins()
          .addAll(plugins);
      log.info(
          "Camunda7[{}]: applying {} engine plugin(s) of the application: {}",
          adapterId,
          plugins.size(),
          plugins
              .stream()
              .map(plugin -> plugin.getClass().getName())
              .toList());
    }

    // what an idle engine may stop doing: it waits for the next due date and does not
    // poll, it wakes on a commit, and it leaves the metrics reporter's timer alone. This
    // is applied for every adapter id, because the metrics reporter is a setting of its own
    io.vanillabp.camunda7.engine.Camunda7JobExecutorSleep.applyTo(adapterId, configuration, properties);
    // how the job executor fetches, locks and orders jobs. The sleep above has added the order
    // by due date, and these keys add theirs in front of it
    io.vanillabp.camunda7.engine.Camunda7JobExecutorSettings.applyTo(configuration, this.jobExecutor,
        jobExecutorSettings);
    // the keys a fork adds. They come after the adapter's own, so a fork can build on them
    additionalSettings.applyTo(configuration, this.jobExecutor);

    // the FEEL implementation decisions are evaluated with. The older one needs no FEEL
    // engine library, which is what an application needs next to the Operaton adapter
    io.vanillabp.camunda7.engine.Camunda7DmnFeelLegacyBehavior.applyTo(adapterId, configuration, properties);

    // the history level and the ids of version 1, whose engine Camunda's Spring Boot starter
    // built. The engine stores the level in the database and does not start with another
    // one, so a database of version 1 needs 'full'. See decision 58 in the repository's
    // DECISIONS.md
    io.vanillabp.camunda7.engine.Camunda7HistoryLevel.applyTo(adapterId, configuration, properties);
    io.vanillabp.camunda7.engine.Camunda7IdGenerator.applyTo(adapterId, configuration, properties);

    // what an extension contributes to THIS engine: parse listeners before or after
    // VanillaBP's own, and a history event handler installed next to the engine's
    io.vanillabp.camunda7.engine.Camunda7EngineCustomizers
        .apply(
            adapterId,
            configuration,
            applicationContext
                .getBeanProvider(io.vanillabp.camunda7.engine.Camunda7EngineCustomizer.class)
                .orderedStream()
                .toList());

    // a plugin of the application runs after everything above. So it could change a
    // setting the adapter sets itself without anybody noticing. This puts a watch around
    // the plugins, which names each such change and the plugin which made it
    io.vanillabp.camunda7.engine.Camunda7AdapterSettingsGuard
        .watch(
            adapterId,
            configuration,
            properties.isAllowPluginsToChangeAdapterSettings(),
            SETTINGS_ONLY_SPRING_BOOT_HAS);

    try {
      this.processEngine = configuration.buildProcessEngine();
    } catch (final RuntimeException | LinkageError e) {
      // a FEEL engine library which does not fit Camunda 7 surfaces here as a linkage
      // error. The developer gets the remedy instead of a NoSuchMethodError
      io.vanillabp.camunda7.engine.Camunda7DmnFeelLegacyBehavior.explainWhyTheEngineDidNotStart(adapterId, properties,
          e);
      // a history level the engine does not know, or one which differs from the level in
      // the database. The developer gets the key and the stored level
      io.vanillabp.camunda7.engine.Camunda7HistoryLevel.explainWhyTheEngineDidNotStart(adapterId, configuration,
          properties, e);
      throw e;
    }
    io.vanillabp.camunda7.engine.Camunda7HistoryCleanup
        .whyNothingIsDeleted(adapterId, configuration)
        .ifPresent(log::info);
    this.jobExecutorLifecycle = new Camunda7JobExecutorLifecycle(adapterId, this.jobExecutor);

  }

  /**
   * Resolves the {@link DataSource} bean which <code>data-source-name</code> names. If it
   * is missing, it fails with a GUIDING message which lists the datasource beans there
   * are. Setting up datasources is the application's job. So a missing bean is a
   * configuration defect, and the developer has to learn about it with the remedy named.
   */
  private DataSource resolveNamedDataSource() {

    final var dataSourceName = properties.getDataSourceName();
    try {
      return applicationContext.getBean(dataSourceName, DataSource.class);
    } catch (final BeansException e) {
      throw new IllegalStateException(
          """
              Camunda 7 adapter '%s' references the datasource bean '%s' \
              ('vanillabp.adapters.%s.data-source-name') but no such DataSource bean exists! Define a \
              DataSource bean of that name in your application (setting up datasources is the \
              application's concern - VanillaBP never builds its own pool). Available DataSource \
              beans: %s."""
              .formatted(
                  adapterId,
                  dataSourceName,
                  adapterId,
                  String.join(", ", applicationContext.getBeanNamesForType(DataSource.class))), e);
    }

  }

  /**
   * Whether the datasource is the one Spring injects by type: a <code>&#64;Primary</code>
   * bean, or the only bean which is a default candidate. The application's own transactions
   * run on it, so an engine on it can join them.
   *
   * @param dataSource The datasource the engine gets
   * @return Whether it is the application's default datasource
   */
  private boolean isTheApplicationsDefaultDataSource(
      final DataSource dataSource) {

    return applicationContext
        .getBeanProvider(DataSource.class)
        .getIfUnique() == dataSource;

  }

  /**
   * The bean name of the datasource the engine runs on, so that two adapter ids on one
   * datasource compare equal whatever their keys say. The application's default datasource
   * has no name here. It is the one Spring injects by type, and an id without a
   * <code>data-source-name</code> on it, or with the bean name of it, is the same engine.
   *
   * @param dataSource The datasource the engine gets
   * @return The bean name, or <code>null</code> for the application's default datasource
   */
  private String nameOfTheDataSource(
      final DataSource dataSource) {

    if (isTheApplicationsDefaultDataSource(dataSource)) {
      return null;
    }
    for (final var name : applicationContext.getBeanNamesForType(DataSource.class)) {
      try {
        if (applicationContext.getBean(name, DataSource.class) == dataSource) {
          return name;
        }
      } catch (final BeansException e) {
        // a datasource which cannot be created is not the one the engine got
      }
    }
    // only a datasource which is no bean of this context gets here, and it is the one the
    // key names
    return properties.usesSeparateDataSource()
        ? properties.getDataSourceName()
        : Camunda7EngineDatabase.VERSION_ONE_DATA_SOURCE;

  }

  /**
   * What makes this engine a different one from the engines of other adapter ids. The
   * deployment service compares it at startup (see
   * {@link io.vanillabp.camunda7.engine.Camunda7InstanceIdentity}).
   *
   * @return The datasource the engine really runs on and its table prefix
   */
  public io.vanillabp.camunda7.engine.Camunda7InstanceIdentity getInstanceIdentity() {

    return instanceIdentity;

  }

  /**
   * Which configured adapter id this engine belongs to.
   *
   * @return The adapter id
   */
  public String getAdapterId() {

    return adapterId;

  }

  /**
   * The engine itself, for a caller which needs something none of the services below
   * offers.
   *
   * @return The embedded engine of this adapter id
   */
  public ProcessEngine getProcessEngine() {

    return processEngine;

  }

  /**
   * The engine's runtime, where a workflow is started and a message is correlated.
   *
   * @return The runtime service of this engine
   */
  public RuntimeService getRuntimeService() {

    return processEngine.getRuntimeService();

  }

  /**
   * The engine's tasks, where a user task is completed.
   *
   * @return The task service of this engine
   */
  public org.camunda.bpm.engine.TaskService getTaskService() {

    return processEngine.getTaskService();

  }

  /**
   * The engine's repository, where the resources of a workflow module are deployed.
   *
   * @return The repository service of this engine
   */
  public RepositoryService getRepositoryService() {

    return processEngine.getRepositoryService();

  }

  /**
   * The engine's history, which is what the viewer API reads.
   *
   * @return The history service of this engine
   */
  public org.camunda.bpm.engine.HistoryService getHistoryService() {

    return processEngine.getHistoryService();

  }

  /**
   * Whether this engine has a datasource of its own. On the application's default
   * datasource an engine command joins the caller's transaction. That guarantee is why
   * people choose an embedded engine. On a named datasource it cannot join.
   *
   * @return Whether this adapter id's engine runs on a datasource other than the
   *         application's default one (see class comment)
   */
  public boolean usesSeparateDataSource() {

    return ownDataSource;

  }

  /**
   * Visible for tests asserting the deferred activation.
   *
   * @return Whether the job executor is currently active
   */
  public boolean isJobExecutorActive() {

    return (jobExecutorLifecycle != null) && jobExecutorLifecycle.isActive();

  }

  @Override
  public void startWorkflowProcessing(
      final String workflowModuleId) {

    jobExecutorLifecycle.startWorkflowProcessing(workflowModuleId);

  }

  @Override
  public void stopWorkflowProcessing(
      final String workflowModuleId) {

    jobExecutorLifecycle.stopWorkflowProcessing(workflowModuleId);

  }

  /**
   * Shutdown order: job executor stop &rarr; engine close &rarr; thread pool shutdown.
   * The application provides the datasource, so the adapter does NOT close it. Safe to
   * call more than once.
   */
  @Override
  public synchronized void close() {

    if (closed) {
      return;
    }
    closed = true;

    if (jobExecutorLifecycle != null) {
      jobExecutorLifecycle.shutdown();
    }
    if (processEngine != null) {
      processEngine.close();
    }
    if (taskExecutor != null) {
      taskExecutor.shutdown();
    }
    log.debug("Camunda7[{}]: engine closed", adapterId);

  }

}
