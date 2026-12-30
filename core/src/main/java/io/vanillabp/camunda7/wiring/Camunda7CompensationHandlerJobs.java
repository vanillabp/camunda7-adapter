package io.vanillabp.camunda7.wiring;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.camunda.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.camunda.bpm.engine.impl.event.CompensationEventHandler;
import org.camunda.bpm.engine.impl.event.EventHandler;
import org.camunda.bpm.engine.impl.interceptor.AtomicOperationInvocation;
import org.camunda.bpm.engine.impl.interceptor.CommandContext;
import org.camunda.bpm.engine.impl.jobexecutor.AsyncContinuationJobHandler;
import org.camunda.bpm.engine.impl.jobexecutor.JobHandler;
import org.camunda.bpm.engine.impl.persistence.entity.EventSubscriptionEntity;
import org.camunda.bpm.engine.impl.persistence.entity.ExecutionEntity;
import org.camunda.bpm.engine.impl.pvm.delegate.CompositeActivityBehavior;
import org.camunda.bpm.engine.impl.pvm.runtime.CompensationBehavior;
import org.camunda.bpm.engine.impl.pvm.runtime.operation.PvmAtomicOperation;

/**
 * Gives each compensation handler a job, and so a transaction of its own, like every other
 * service-like task has it.
 * <p>
 * The parse listener sets <code>asyncBefore</code> on a compensation handler as well. The
 * engine never reads the flag there. It starts a handler with an operation which does not ask
 * for it, so all handlers of a throw event run in the transaction of that event. The engine
 * lets somebody replace two of its parts, and both are needed:
 * <ul>
 * <li>The event handler for compensation. This one writes the job which the flag asks for, and
 * does not start the handler itself.</li>
 * <li>The job handler for asynchronous continuations. This one starts the compensation handler
 * the way the engine starts it without a job. The operation the job names creates another scope
 * for a handler with an input or output mapping. The engine does not expect one there, and the
 * handler fails when it ends.</li>
 * </ul>
 * The job is the ordinary job of <code>asyncBefore</code>, at the element of the handler. So
 * its retries, its incident and its place in the engine's cockpit are the ones of any other
 * service task. The model does not change. And it holds for every version of a process the
 * engine still has, because nothing of it is written into a deployment.
 * <p>
 * Only a handler with the flag, in a process which this application claims, gets a job. A
 * handler which waits, and a subprocess or a call activity as a handler, start as before. The
 * service tasks inside of them have a job each anyway.
 * <p>
 * Why it is done, what it changes, and what it says about the order of the handlers, is in
 * {@code DECISIONS.pending/a-compensation-handler-runs-in-its-own-transaction.md}.
 */
public final class Camunda7CompensationHandlerJobs {

  private Camunda7CompensationHandlerJobs() {
  }

  /**
   * Replaces the two parts of the engine. Call it before the engine is built.
   *
   * @param configuration The engine to be built
   * @param taskRegistry The registry of this engine, which knows the claimed processes
   */
  public static void applyTo(
      final ProcessEngineConfigurationImpl configuration,
      final Camunda7TaskRegistry taskRegistry) {

    final var eventHandlers = new ArrayList<EventHandler>(
        configuration.getCustomEventHandlers() == null
            ? List.of()
            : configuration.getCustomEventHandlers());
    eventHandlers.add(new CompensationWritesAJob(taskRegistry));
    configuration.setCustomEventHandlers(eventHandlers);

    putJobHandler(configuration, new JobStartsTheCompensationHandler());

  }

  /**
   * Adds a job handler. The list has no element type here, because the engine and its forks
   * declare it in different ways: <code>List&lt;JobHandler&gt;</code> and
   * <code>List&lt;JobHandler&lt;?&gt;&gt;</code>.
   */
  @SuppressWarnings({
      "rawtypes", "unchecked"
  })
  private static void putJobHandler(
      final ProcessEngineConfigurationImpl configuration,
      final JobHandler jobHandler) {

    final List jobHandlers = new ArrayList(
        configuration.getCustomJobHandlers() == null
            ? List.of()
            : configuration.getCustomJobHandlers());
    jobHandlers.add(jobHandler);
    configuration.setCustomJobHandlers(jobHandlers);

  }

  /**
   * Runs for every handler of a throw event, one after the other, in the transaction of that
   * event.
   */
  private static final class CompensationWritesAJob extends CompensationEventHandler {

    private final Camunda7TaskRegistry taskRegistry;

    private CompensationWritesAJob(
        final Camunda7TaskRegistry taskRegistry) {

      this.taskRegistry = taskRegistry;

    }

    @Override
    public void handleEvent(
        final EventSubscriptionEntity compensation,
        final Object payload,
        final Object localPayload,
        final Object payloadToTriggeredScope,
        final String businessKey,
        final CommandContext commandContext) {

      if (!getsAJob(compensation)) {
        super.handleEvent(
            compensation,
            payload,
            localPayload,
            payloadToTriggeredScope,
            businessKey,
            commandContext);
        return;
      }

      // the same steps as in the method of the engine, up to the one which starts the handler
      compensation.delete();
      final var compensating = commandContext
          .getExecutionManager()
          .findExecutionById(compensation.getConfiguration());
      compensating.setActive(true);
      if (compensating.getActivity().getActivityBehavior() instanceof CompositeActivityBehavior) {
        compensating.getParent().setActivityInstanceId(compensating.getActivityInstanceId());
      }
      compensating.setActivity(compensation.getActivity());
      // now the execution gets the shape of one which waits for the job of its element: it has no
      // instance of the element, and it is no scope. The engine shows it below the throw event
      // then. And only then can it remove the execution when the workflow is deleted or something
      // cancels the compensation. The job makes it a scope again
      compensating.setActivityInstanceId(null);
      compensating.setScope(false);
      // the job is written right here and not through 'performOperation'. That one collects the
      // jobs and writes them in the reverse order. The engine asks for the handlers in the order
      // it wants them to run, and the first job written usually runs first
      compensating
          .scheduleAtomicOperationAsync(
              new AtomicOperationInvocation(
                  PvmAtomicOperation.ACTIVITY_START_CREATE_SCOPE, compensating, true));

    }

    private boolean getsAJob(
        final EventSubscriptionEntity compensation) {

      final var handler = compensation.getActivity();
      if (!handler.isCompensationHandler() || !handler.isAsyncBefore()) {
        return false;
      }
      // a process nobody claims stays as modelled, also where its model sets the flag. See
      // decision 43 in the repository's DECISIONS.md
      final var processDefinition = compensation.getProcessDefinition();
      return taskRegistry
          .claimsTheProcessDefinition(
              processDefinition.getTenantId(),
              processDefinition.getKey());

    }

  }

  /**
   * Runs every asynchronous continuation of the engine. All but the ones written above go to the
   * engine's own method.
   */
  private static final class JobStartsTheCompensationHandler extends AsyncContinuationJobHandler {

    @Override
    public void execute(
        final AsyncContinuationConfiguration configuration,
        final ExecutionEntity execution,
        final CommandContext commandContext,
        final String tenantId) {

      if (!startsACompensationHandler(configuration, execution)) {
        super.execute(configuration, execution, commandContext, tenantId);
        return;
      }
      execution.setScope(true);
      execution.performOperation(PvmAtomicOperation.ACTIVITY_START);

    }

    /**
     * A handler can also be started by hand, with a modification of the process instance. The
     * engine runs it like any other element then. What tells the two apart is the question the
     * engine itself asks when a handler ends: does an execution above it throw a compensation?
     * <p>
     * A round of a handler with a loop would pass this question as well, because the element
     * inside of the loop is the one marked for compensation. No such round exists today: the
     * engine starts that element once and never starts the loop. An engine which starts the loop
     * needs a third question here. A test runs such handlers, so it will tell.
     */
    private static boolean startsACompensationHandler(
        final AsyncContinuationConfiguration configuration,
        final ExecutionEntity execution) {

      if (!PvmAtomicOperation.ACTIVITY_START_CREATE_SCOPE
          .getCanonicalName()
          .equals(configuration.getAtomicOperation()) || !execution.getActivity().isCompensationHandler()) {
        return false;
      }
      return Stream
          .iterate(execution.getParent(), Objects::nonNull, ExecutionEntity::getParent)
          .anyMatch(CompensationBehavior::isCompensationThrowing);

    }

  }

}
