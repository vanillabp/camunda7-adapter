package io.vanillabp.coverage;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.regex.Pattern;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.test.utils.CoverageGate;
import io.vanillabp.integration.test.utils.ErrorCodesReachingTheEngine;
import io.vanillabp.integration.test.utils.ErrorCodesReachingTheEngine.ErrorCommand;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A BPMN error code is scoped before it reaches the engine, on every path which sends one.
 * <p>
 * Under <code>use-prefix</code> the model carries the code with the workflow module in front
 * of it. A code sent without the prefix finds no boundary event, and nothing says so. A test
 * for each path would not find the path somebody forgets, because nobody wrote a test for it.
 * So this test reads the sources and asks the question of every call site, also of the ones
 * added later. The rule itself is the platform's, see {@link ErrorCodesReachingTheEngine}.
 */
@ExtendWith(SuppressOutputExtension.class)
public class ErrorCodesReachingTheEngineTest {

  /**
   * The two ways this adapter hands an error code to the engine. A {@code BpmnError} is thrown
   * by the behavior of a service task, or propagated by it when a task is canceled. The code is
   * its first argument. A user task is canceled through the task service, and there the code is
   * the second argument, after the task id.
   */
  private static final List<ErrorCommand> COMMANDS = List
      .of(
          new ErrorCommand(Pattern.compile("new\\s+BpmnError\\s*\\("), 0),
          new ErrorCommand(Pattern.compile("\\.handleBpmnError\\s*\\("), 1));

  @Test
  @DisplayName("Every error code this adapter sends to the engine goes through a scoping helper")
  public void everyErrorCodeIsScoped() {

    final var offenders = ErrorCodesReachingTheEngine
        .unscopedErrorCodes(CoverageGate.repositoryRoot("coverage.repository.root"), COMMANDS);

    assertTrue(offenders.isEmpty(), () -> ErrorCodesReachingTheEngine.describeUnscopedErrorCodes(offenders));

  }

  @Test
  @DisplayName("The scan finds the call sites it is about")
  public void theScanFindsTheCallSites() {

    final var root = CoverageGate.repositoryRoot("coverage.repository.root");

    final var callSites = ErrorCodesReachingTheEngine.callSites(root, COMMANDS);

    assertTrue(
        callSites > 0,
        () -> "The check above read the sources below '"
            + root
            + "' and found no place where an error code reaches the engine. Either a command "
            + "was renamed, and the check has to learn the new name, or it looks in the wrong "
            + "directory. Until then it holds nothing.");

  }

}
