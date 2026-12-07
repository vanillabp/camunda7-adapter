package io.vanillabp.camunda7.quarkus.additionalkeys;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A key of the engine's own Quarkus extension which a fork's key replaces ends the start, and the
 * message names the fork's key instead of saying that VanillaBP has no key for it. The fork's
 * class is {@link Camunda7ExclusiveAcquisitionKeys}.
 * <p>
 * The name of this class ends in <code>EngineExtensionKeysTest</code> on purpose. The sync recipe
 * of a fork writes the fork's prefix into such a test, because a fork checks the keys of its own
 * extension only.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7ReplacedEngineExtensionKeysTest {

  private static final String REPLACED = "quarkus.camunda."
      + Camunda7ExclusiveAcquisitionKeys.REPLACED_EXTENSION_KEY;

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> Camunda7AdditionalKeysApplication.archive("application"))
      .overrideConfigKey(REPLACED, "true")
      .assertException(throwable -> {
        final var message = Camunda7AdditionalKeysApplication.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + REPLACED
                + "': Write '"
                + Camunda7AdditionalKeysApplication.KEY
                + "' instead."),
            () -> "expected the hint which names the fork's key but got:\n"
                + message);
      });

  @Test
  public void aReplacedKeyNamesTheForksKey() {
    // never runs, because the start fails as expected
  }

}
