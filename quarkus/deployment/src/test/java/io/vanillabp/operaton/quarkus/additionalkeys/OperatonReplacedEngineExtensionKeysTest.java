package io.vanillabp.operaton.quarkus.additionalkeys;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A key of the engine's own Quarkus extension which a fork's key replaces ends the start, and the
 * message names the fork's key instead of saying that VanillaBP has no key for it. The fork's
 * class is {@link OperatonExclusiveAcquisitionKeys}.
 * <p>
 * The name of this class ends in <code>EngineExtensionKeysTest</code> on purpose. The sync recipe
 * of a fork writes the fork's prefix into such a test, because a fork checks the keys of its own
 * extension only.
 */
@ExtendWith(SuppressOutputExtension.class)
public class OperatonReplacedEngineExtensionKeysTest {

  private static final String REPLACED = "quarkus.operaton."
      + OperatonExclusiveAcquisitionKeys.REPLACED_EXTENSION_KEY;

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> OperatonAdditionalKeysApplication.archive("application"))
      .overrideConfigKey(REPLACED, "true")
      .assertException(throwable -> {
        final var message = OperatonAdditionalKeysApplication.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + REPLACED
                + "': Write '"
                + OperatonAdditionalKeysApplication.KEY
                + "' instead."),
            () -> "expected the hint which names the fork's key but got:\n"
                + message);
      });

  @Test
  public void aReplacedKeyNamesTheForksKey() {
    // never runs, because the start fails as expected
  }

}
