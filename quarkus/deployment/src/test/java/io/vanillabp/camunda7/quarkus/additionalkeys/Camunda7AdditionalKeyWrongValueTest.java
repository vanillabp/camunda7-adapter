package io.vanillabp.camunda7.quarkus.additionalkeys;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A wrong value of a key a fork adds ends the start on Quarkus, with the same message as on Spring
 * Boot.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7AdditionalKeyWrongValueTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> Camunda7AdditionalKeysApplication.archive("wrong-value"))
      .assertException(throwable -> {
        final var message = Camunda7AdditionalKeysApplication.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + Camunda7AdditionalKeysApplication.KEY
                + "' is 'maybe'. Write true or false."),
            () -> "expected the guiding startup failure but got:\n"
                + message);
      });

  @Test
  public void aWrongValueEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
