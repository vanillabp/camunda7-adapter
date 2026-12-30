package io.vanillabp.camunda7.wiring;

import org.camunda.bpm.engine.ActivityTypes;
import org.camunda.bpm.engine.impl.bpmn.helper.BpmnProperties;
import org.camunda.bpm.engine.impl.bpmn.parser.AbstractBpmnParseListener;
import org.camunda.bpm.engine.impl.pvm.process.ActivityImpl;
import org.camunda.bpm.engine.impl.pvm.process.ScopeImpl;
import org.camunda.bpm.engine.impl.util.xml.Element;

/**
 * Decides where a transaction of a workflow begins and ends, so nobody has to model it. The
 * boundaries are the ones version 1 set. This happens at parse time. The deployed BPMN XML stays
 * as it is, only the parsed process definition carries the flags.
 * <p>
 * <strong>What runs code of the application</strong> gets <code>asyncBefore</code> AND
 * <code>asyncAfter</code>: service, send, business rule and script tasks, and a message throw or
 * message end event which has an implementation. So each of them runs in its own job transaction,
 * and the transaction ends when the element completes. Running several of them in one transaction
 * is an anti-pattern. Its scope would depend on the engine and surprise people. And a late
 * failure would roll back work which had already completed, and would run it again.
 * <p>
 * <strong>User and receive tasks</strong> only get <code>asyncAfter</code>. They wait, so the
 * transaction before them ends anyway.
 * <p>
 * <strong>Everything which only routes or waits</strong> has no flag, also where the model asks
 * for one: start events, gateways, plain and manual tasks, subprocesses, call activities, catch
 * events and boundary events. The flags of their neighbours are enough. There are two exceptions:
 * the message start event of an event subprocess gets <code>asyncBefore</code>, and an activity
 * with an error boundary event gets <code>asyncAfter</code>.
 * <p>
 * <strong>As modelled</strong> stay the throw and end events without an implementation, and the
 * body of a multi-instance activity. Version 1 left them alone as well.
 * <p>
 * <strong>A compensation handler</strong> gets the flags of its kind like any other element. The
 * engine does not read them there by itself. {@link Camunda7CompensationHandlerJobs} makes it do
 * so.
 * <p>
 * The table with every element, and the places which differ from version 1, are in
 * {@code DECISIONS.pending/transaction-boundaries-of-version-1.md}.
 * <p>
 * Each callback below decides for one element. A callback of the engine for an event definition
 * comes before the one of the event itself, so only the callback of the event is used.
 * <p>
 * Decision 5 in the repository's DECISIONS.md says why this adapter changes the model it deploys
 * at all, and what limits each change.
 * <p>
 * The engine runs this for every model it parses, whoever deployed it. Only a process which a
 * <code>&#64;WorkflowService</code> class of this application claims gets anything. Two kinds of
 * process stay as modelled, flags included: a process this application deploys without claiming
 * it, and a process somebody else deployed into the same engine. See decision 43 of
 * {@code DECISIONS.md}.
 */
public class Camunda7AsyncBpmnParseListener extends AbstractBpmnParseListener {

  private static final org.slf4j.Logger log = org.slf4j.LoggerFactory
      .getLogger(Camunda7AsyncBpmnParseListener.class);

  /**
   * The types the engine gives to a message event which has an implementation. A message event
   * without one gets another type and throws nothing, so the type alone tells the two apart.
   */
  private static final java.util.Set<String> MESSAGE_EVENTS_WITH_AN_IMPLEMENTATION = java.util.Set
      .of(ActivityTypes.INTERMEDIATE_EVENT_MESSAGE_THROW, ActivityTypes.END_EVENT_MESSAGE);

  /**
   * The tasks which run code of the application or a decision of it.
   */
  private static final java.util.Set<String> SERVICE_LIKE_TASKS = java.util.Set
      .of(
          ActivityTypes.TASK_SERVICE,
          ActivityTypes.TASK_SEND_TASK,
          ActivityTypes.TASK_BUSINESS_RULE,
          ActivityTypes.TASK_SCRIPT);

  /**
   * The two flags the model asked for at one element.
   */
  private record ModelledFlags(
                               boolean asyncBefore,
                               boolean asyncAfter) {
  }

  /**
   * What the models being parsed right now asked for, by element id. This listener replaces the
   * flags, so afterwards nothing else knows them. {@link #parseProcess} is the last callback of a
   * process. It takes the entry out and reports it. A parse which fails never gets there, and
   * then the weak key lets the entry go.
   */
  private final java.util.Map<Object, java.util.Map<String, ModelledFlags>> flagsOfModelsBeingParsed = java.util.Collections
      .synchronizedMap(new java.util.WeakHashMap<>());

  /**
   * Delivers CANCELED lifecycle events to the handlers which subscribe to them. It is attached
   * as an END execution listener to service-like activities, events which throw a message
   * included (see
   * {@link Camunda7TaskCancellationListener}).
   */
  private final Camunda7TaskCancellationListener cancellationListener;

  /**
   * Tells optional <code>&#64;WorkflowTask</code> handlers about the lifecycle events of user
   * tasks. It is attached to user tasks for the engine's CREATE and DELETE task-listener
   * events.
   */
  private final Camunda7UserTaskEventListener userTaskEventListener;

  /**
   * Decides what a start of a workflow means. Where nobody started the workflow through
   * VanillaBP, it lets the application build the workflow aggregate. It is attached to every
   * start event of the process itself. May be <code>null</code>. An engine built without it
   * does not serve such processes.
   */
  private final java.util.function.Function<io.vanillabp.spi.service.BpmsStartTrigger.Kind, org.camunda.bpm.engine.delegate.ExecutionListener> bpmsInitiatedStartListenerFactory;

  /**
   * Tells the application that a workflow ended. It is attached to the PROCESS scope, but only
   * where a <code>&#64;WorkflowEnded</code> method exists. May be <code>null</code>. An engine
   * built without it never tells.
   */
  private io.vanillabp.camunda7.wiring.Camunda7WorkflowEndedListener workflowEndedListener;

  /**
   * Decides whether a process definition needs the end listener. It takes the tenant and the
   * process definition key, because that pair is what the engine reports at parse time.
   */
  private java.util.function.BiPredicate<String, String> workflowEndedHandlerExists;

  /**
   * Hands over the end-of-workflow notification.
   *
   * @param workflowEndedListener The listener to attach
   * @param workflowEndedHandlerExists Whether a process definition needs it
   */
  public void setWorkflowEnded(
      final io.vanillabp.camunda7.wiring.Camunda7WorkflowEndedListener workflowEndedListener,
      final java.util.function.BiPredicate<String, String> workflowEndedHandlerExists) {

    this.workflowEndedListener = workflowEndedListener;
    this.workflowEndedHandlerExists = workflowEndedHandlerExists;

  }

  /**
   * Whether the application claims the process the element belongs to. Only an engine built for
   * a test has no registry. Then every process counts as claimed.
   *
   * @param scope The scope the engine is parsing
   * @return Whether this listener may change anything of the process
   */
  private boolean theApplicationClaims(
      final ScopeImpl scope) {

    final var registry = cancellationListener != null
        ? cancellationListener.taskRegistry()
        : null;
    if (registry == null) {
      return true;
    }
    final var processDefinition = (org.camunda.bpm.engine.impl.persistence.entity.ProcessDefinitionEntity) scope
        .getProcessDefinition();
    return registry.claimsTheProcessDefinition(processDefinition.getTenantId(), processDefinition.getKey());

  }

  @Override
  public void parseProcess(
      final Element processElement,
      final org.camunda.bpm.engine.impl.persistence.entity.ProcessDefinitionEntity processDefinition) {

    if (!theApplicationClaims(processDefinition)) {
      return;
    }
    reportTheFlagsWhichWereTakenAway(processDefinition);
    attachCancellationToElementsCarryingAServedListener(processDefinition);
    if ((workflowEndedListener == null) || (workflowEndedHandlerExists == null)) {
      return;
    }
    // a model must not pay for a notification the application did not ask for
    if (!workflowEndedHandlerExists.test(processDefinition.getTenantId(), processDefinition.getKey())) {
      log.debug(
          "Camunda7: no end listener for process definition '{}' (tenant '{}') - nothing asked "
              + "for the end of its workflows at the moment the engine parsed it",
          processDefinition.getKey(),
          processDefinition.getTenantId());
      return;
    }
    log.debug(
        "Camunda7: end listener attached to process definition '{}' (tenant '{}')",
        processDefinition.getKey(),
        processDefinition.getTenantId());
    // 'addListener', not the deprecated 'addExecutionListener', which only delegates here.
    // And not 'addBuiltInListener' either. A built-in listener belongs to the ENGINE. It is
    // the only kind which still runs when a caller skips custom listeners
    // (AbstractEventAtomicOperation then asks getBuiltInListeners). If the notification moved
    // there, it would fire on a forced deletion as well. That would change the behaviour. The
    // cancellation and start listeners below register the same way
    processDefinition
        .addListener(
            org.camunda.bpm.engine.delegate.ExecutionListener.EVENTNAME_END,
            workflowEndedListener);

  }

  /**
   * Attaches the cancellation listener to every element of the process which carries a listener
   * somebody modelled and this application serves.
   * <p>
   * This is read here and not in one of the {@code parseXxx} methods. A listener may sit on any
   * element a modeller can select. Asking the parsed process once is shorter than a method per
   * element type. When this runs, the engine has parsed the whole scope, so the activities are
   * there to be found.
   * <p>
   * An element which already carries the listener is left alone. Every service-like activity
   * carries it, because the transaction boundaries put it there. A second copy would report one
   * cancellation twice.
   *
   * @param processDefinition The parsed process
   */
  private void attachCancellationToElementsCarryingAServedListener(
      final org.camunda.bpm.engine.impl.persistence.entity.ProcessDefinitionEntity processDefinition) {

    if (cancellationListener == null) {
      return;
    }
    final var workflowModuleId = cancellationListener
        .taskRegistry()
        .resolveWorkflowModuleId(processDefinition.getTenantId(), processDefinition.getKey());
    if (workflowModuleId == null) {
      // a process of another application on the same engine, or one this adapter has not wired
      // yet. None of it is VanillaBP's business
      return;
    }
    cancellationListener
        .taskRegistry()
        .listenersNeedingACancellation(workflowModuleId, processDefinition.getKey())
        .forEach(listener -> {
          final var activity = processDefinition.findActivity(listener.elementId());
          if (activity == null) {
            // a listener on something which is no activity of the engine. A modeller gets there
            // with a sequence flow. Such an element is never canceled
            log.debug(
                "Camunda7: the element '{}' of process definition '{}' carries a served listener "
                    + "but is no activity, so it is never canceled and nothing is attached",
                listener.elementId(),
                processDefinition.getKey());
            return;
          }
          if (activity
              .getListeners(org.camunda.bpm.engine.delegate.ExecutionListener.EVENTNAME_END)
              .contains(cancellationListener)) {
            return;
          }
          activity
              .addListener(
                  org.camunda.bpm.engine.delegate.ExecutionListener.EVENTNAME_END,
                  cancellationListener);
        });

  }

  /**
   * Convenience constructor for an engine which reports no start the BPMS decided on. The
   * models are parsed and the listeners are attached all the same.
   *
   * @param cancellationListener What is attached to an activity whose cancelation a method
   *          wants to hear about
   * @param userTaskEventListener What is attached to a user task
   */
  public Camunda7AsyncBpmnParseListener(
      final Camunda7TaskCancellationListener cancellationListener,
      final Camunda7UserTaskEventListener userTaskEventListener) {

    this(cancellationListener, userTaskEventListener, null);

  }

  /**
   * The constructor the platform integrations use. The factory is asked once per start event
   * the engine fires on its own. The listener has to know which kind of trigger it sits on, and
   * that is decided while the model is parsed.
   *
   * @param cancellationListener What is attached to an activity whose cancelation a method
   *          wants to hear about
   * @param userTaskEventListener What is attached to a user task
   * @param bpmsInitiatedStartListenerFactory Builds the listener of a start event the
   *          engine fires itself, or <code>null</code> where no method asks for one
   */
  public Camunda7AsyncBpmnParseListener(
      final Camunda7TaskCancellationListener cancellationListener,
      final Camunda7UserTaskEventListener userTaskEventListener,
      final java.util.function.Function<io.vanillabp.spi.service.BpmsStartTrigger.Kind, org.camunda.bpm.engine.delegate.ExecutionListener> bpmsInitiatedStartListenerFactory) {

    this.cancellationListener = cancellationListener;
    this.userTaskEventListener = userTaskEventListener;
    this.bpmsInitiatedStartListenerFactory = bpmsInitiatedStartListenerFactory;

  }

  @Override
  public void parseStartEvent(
      final Element startEventElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    if (!theApplicationClaims(scope)) {
      return;
    }
    // a start event of an event subprocess fires inside a workflow which is already
    // running and already has its aggregate. So nothing has to be built for it
    if (!Camunda7StartEvents.startsTheWorkflow(scope)) {
      // the message which arrives here is delivered once the engine wrote the job. What the
      // event subprocess does then has a transaction of its own
      setFlags(
          activity,
          ActivityTypes.START_EVENT_MESSAGE.equals(typeOf(activity)),
          false);
      return;
    }
    // no flag, also not at a message start event, where version 1 set 'asyncBefore'. The
    // listener below has to run in the command which creates the instance. It names the workflow
    // and builds its aggregate, or refuses the start, and whoever starts the workflow has to be
    // told about a refusal. A job in between would answer "started" first
    setFlags(activity, false, false);
    if (bpmsInitiatedStartListenerFactory == null) {
      return;
    }
    // EVERY start event of the process carries the listener, the plain one included. What a
    // start means is read from the state of the workflow, not from the kind of its start
    // event. See decision 28 in the repository's DECISIONS.md
    final var kind = Camunda7StartEvents.kindOf(startEventElement);
    activity
        .addListener(
            org.camunda.bpm.engine.delegate.ExecutionListener.EVENTNAME_START,
            bpmsInitiatedStartListenerFactory.apply(kind));

  }

  private static String typeOf(
      final ActivityImpl activity) {

    return activity.getProperties().get(BpmnProperties.TYPE);

  }

  /**
   * Sets both flags of an element and remembers what the model asked for.
   * <p>
   * A job made for one of these flags is exclusive: the engine runs no second one of the same
   * workflow next to it. Where the model has the flag itself, the engine keeps the job the model
   * describes. So a modelled <code>exclusive="false"</code> stays.
   *
   * @param activity The element
   * @param asyncBefore Whether a transaction begins before the element
   * @param asyncAfter Whether the transaction of the element ends after it
   */
  private void setFlags(
      final ActivityImpl activity,
      final boolean asyncBefore,
      final boolean asyncAfter) {

    if (activity.isAsyncBefore() || activity.isAsyncAfter()) {
      flagsOfModelsBeingParsed
          .computeIfAbsent(
              activity.getProcessDefinition(),
              processDefinition -> new java.util.LinkedHashMap<>())
          // an element with an error boundary event is decided about twice. Only the first time
          // it still has the flags of the model
          .putIfAbsent(
              activity.getActivityId(),
              new ModelledFlags(activity.isAsyncBefore(), activity.isAsyncAfter()));
    }
    activity.setAsyncBefore(asyncBefore, true);
    activity.setAsyncAfter(asyncAfter, true);

  }

  /**
   * Says which flags of the model do not count. A modeller sets such a flag for a reason and
   * would otherwise look for the job it does not create. It is INFO and not WARN: the model is
   * fine, and nobody has to do anything.
   * <p>
   * It is said while the engine reads the model, and so also for a version it still holds. The
   * flags are taken away there as well, and workflows which wait in that version go on without
   * them.
   *
   * @param processDefinition The parsed process
   */
  private void reportTheFlagsWhichWereTakenAway(
      final org.camunda.bpm.engine.impl.persistence.entity.ProcessDefinitionEntity processDefinition) {

    final var modelled = flagsOfModelsBeingParsed.remove(processDefinition);
    if (modelled == null) {
      return;
    }
    final var takenAway = new java.util.LinkedList<String>();
    modelled.forEach((
        elementId,
        flags) -> {
      final var activity = processDefinition.findActivity(elementId);
      if (flags.asyncBefore() && !activity.isAsyncBefore()) {
        takenAway.add("asyncBefore of '%s'".formatted(elementId));
      }
      if (flags.asyncAfter() && !activity.isAsyncAfter()) {
        takenAway.add("asyncAfter of '%s'".formatted(elementId));
      }
    });
    if (takenAway.isEmpty()) {
      return;
    }
    log.debug(
        "Camunda7: VanillaBP decides where the transactions of BPMN process '{}' (tenant '{}') begin "
            + "and end, so these flags of the model do not count: {}. You can remove them from the "
            + "model.",
        processDefinition.getKey(),
        processDefinition.getTenantId(),
        String.join(", ", takenAway));

  }

  private void asyncBeforeAndAfter(
      final ActivityImpl activity) {

    setFlags(activity, true, true);
    activity.addListener(
        org.camunda.bpm.engine.delegate.ExecutionListener.EVENTNAME_END,
        cancellationListener);

  }

  private void asyncAfterOnly(
      final ActivityImpl activity) {

    setFlags(activity, false, true);

  }

  private void noBoundaryOfItsOwn(
      final ScopeImpl scope,
      final ActivityImpl activity) {

    if (theApplicationClaims(scope)) {
      setFlags(activity, false, false);
    }

  }

  /**
   * An event which throws a message runs code of the application like a service task does. So a
   * failure of what follows must not send the message again. And a method which keeps the event
   * open hears about its cancelation.
   */
  private void likeAServiceTaskWhereAMessageHasAnImplementation(
      final ScopeImpl scope,
      final ActivityImpl activity) {

    if (theApplicationClaims(scope) && MESSAGE_EVENTS_WITH_AN_IMPLEMENTATION.contains(typeOf(activity))) {
      asyncBeforeAndAfter(activity);
    }

  }

  @Override
  public void parseIntermediateThrowEvent(
      final Element intermediateEventElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    likeAServiceTaskWhereAMessageHasAnImplementation(scope, activity);

  }

  @Override
  public void parseEndEvent(
      final Element endEventElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    likeAServiceTaskWhereAMessageHasAnImplementation(scope, activity);

  }

  @Override
  public void parseServiceTask(
      final Element serviceTaskElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    if (theApplicationClaims(scope)) {
      asyncBeforeAndAfter(activity);
    }

  }

  @Override
  public void parseSendTask(
      final Element sendTaskElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    if (theApplicationClaims(scope)) {
      asyncBeforeAndAfter(activity);
    }

  }

  @Override
  public void parseBusinessRuleTask(
      final Element businessRuleTaskElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    if (theApplicationClaims(scope)) {
      asyncBeforeAndAfter(activity);
    }

  }

  @Override
  public void parseScriptTask(
      final Element scriptTaskElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    if (theApplicationClaims(scope)) {
      asyncBeforeAndAfter(activity);
    }

  }

  @Override
  public void parseUserTask(
      final Element userTaskElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    if (!theApplicationClaims(scope)) {
      return;
    }
    asyncAfterOnly(activity);
    // lifecycle notifications of user tasks. The engine's CREATE and DELETE task-listener
    // events reach optional @WorkflowTask handlers. BUILT-IN listeners run before the ones a
    // modeller defined, as in V1
    final var taskDefinition = ((org.camunda.bpm.engine.impl.bpmn.behavior.UserTaskActivityBehavior) activity
        .getActivityBehavior()).getTaskDefinition();
    taskDefinition.addBuiltInTaskListener(
        org.camunda.bpm.engine.delegate.TaskListener.EVENTNAME_CREATE,
        userTaskEventListener);
    taskDefinition.addBuiltInTaskListener(
        org.camunda.bpm.engine.delegate.TaskListener.EVENTNAME_DELETE,
        userTaskEventListener);

  }

  @Override
  public void parseReceiveTask(
      final Element receiveTaskElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    if (theApplicationClaims(scope)) {
      asyncAfterOnly(activity);
    }

  }

  @Override
  public void parseIntermediateCatchEvent(
      final Element intermediateEventElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseBoundaryEvent(
      final Element boundaryEventElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseExclusiveGateway(
      final Element exclusiveGatewayElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseInclusiveGateway(
      final Element inclusiveGatewayElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseParallelGateway(
      final Element parallelGatewayElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseEventBasedGateway(
      final Element eventBasedGatewayElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseTask(
      final Element taskElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseManualTask(
      final Element manualTaskElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseSubProcess(
      final Element subProcessElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseTransaction(
      final Element transactionElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  @Override
  public void parseCallActivity(
      final Element callActivityElement,
      final ScopeImpl scope,
      final ActivityImpl activity) {

    noBoundaryOfItsOwn(scope, activity);

  }

  /**
   * An activity with an error boundary event ends its transaction, except for a service-like
   * task, which ends it anyway.
   * <p>
   * The engine hands over the activity the event is attached to, or the body of a multi-instance
   * activity. Version 1 took it for the event. So it also took <code>asyncBefore</code> away from
   * a service task with such an event. That is not repeated here. Without the flag the method of
   * the task would run in the transaction of whatever came before it.
   */
  @Override
  public void parseBoundaryErrorEventDefinition(
      final Element errorEventDefinitionElement,
      final boolean interrupting,
      final ActivityImpl activityWithTheEvent,
      final ActivityImpl boundaryEvent) {

    if (theApplicationClaims(activityWithTheEvent) && !SERVICE_LIKE_TASKS.contains(typeOf(activityWithTheEvent))) {
      asyncAfterOnly(activityWithTheEvent);
    }

  }

}
