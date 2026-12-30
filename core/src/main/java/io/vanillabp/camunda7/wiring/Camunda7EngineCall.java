package io.vanillabp.camunda7.wiring;

import java.util.function.Function;
import java.util.function.Supplier;

import io.vanillabp.integration.spi.observability.BpmsStep;
import io.vanillabp.integration.spi.observability.DebugTrail;

/**
 * A call of the embedded engine, with its two steps in the trail of the action
 * ({@link DebugTrail}). One step says what the engine is called for. The other one says what it
 * answered, or that it refused.
 * <p>
 * One call here is one question or one command of this adapter. A question may need several
 * queries of the engine. They are one call in the trail, because the reader wants the question
 * and its answer.
 * <p>
 * The engine runs in the thread of the caller. So a command may bring deliveries with it. For
 * example, it runs on to the end of the workflow and tells the application about that. These
 * steps then stand between the two of the command, and each delivery opens a logging context of
 * its own. When a delivery is over, the context of the command is back.
 * <p>
 * What is written are ids and names, and never the message of an exception. A caller must not
 * ask the engine for something only to write it. Where nobody reads the trail, the answer is not
 * even described.
 */
public final class Camunda7EngineCall {

  private static final String NO_TENANT = "<none>";

  private Camunda7EngineCall() {
    // static helper
  }

  /**
   * Asks the engine something, or gives it a command which has an answer.
   *
   * @param <T> The type of the answer
   * @param call What calls the engine
   * @param answer Describes the answer. It runs only where somebody reads the trail, and it must
   *          not call the engine
   * @param what What the engine is called for, with <code>{}</code> for each argument
   * @param arguments The arguments, ids and names only
   * @return What the engine answered
   */
  public static <T> T ask(
      final Supplier<T> call,
      final Function<T, String> answer,
      final String what,
      final Object... arguments) {

    DebugTrail.step(BpmsStep.CALLING_BPMS, what, arguments);
    final T answered;
    try {
      answered = call.get();
    } catch (final RuntimeException e) {
      DebugTrail.step(BpmsStep.BPMS_REFUSED, "{}", e.getClass().getName());
      throw e;
    }
    if (DebugTrail.isOn()) {
      DebugTrail.step(BpmsStep.BPMS_ANSWERED, "{}", answer.apply(answered));
    }
    return answered;

  }

  /**
   * Gives the engine a command which has no answer.
   *
   * @param command What calls the engine
   * @param what What the engine is called for, with <code>{}</code> for each argument
   * @param arguments The arguments, ids and names only
   */
  public static void tell(
      final Runnable command,
      final String what,
      final Object... arguments) {

    ask(() -> {
      command.run();
      return null;
    }, nothing -> "the command was accepted", what, arguments);

  }

  /**
   * How a line names the tenant of a call. A workflow module has none, unless its name-clash
   * avoidance uses tenants.
   *
   * @param tenantId The tenant, or <code>null</code>
   * @return What to write
   */
  public static String nameOfTheTenant(
      final String tenantId) {

    return tenantId == null
        ? NO_TENANT
        : tenantId;

  }

}
