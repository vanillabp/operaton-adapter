package io.vanillabp.operaton.quarkus.skiplocked;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The key of Operaton's Quarkus extension for the same setting ends the start, and the message
 * names <code>vanillabp.adapters.&lt;id&gt;.job-executor.acquire-with-skip-locked</code> instead.
 */
@ExtendWith(SuppressOutputExtension.class)
public class OperatonSkipLockedExtensionKeyTest {

  private static final String REPLACED = "quarkus.operaton.generic-config.job-executor-acquire-with-skip-locked";

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> OperatonSkipLockedApplication.archive("not-set"))
      .overrideConfigKey(REPLACED, "true")
      .assertException(throwable -> {
        final var message = OperatonSkipLockedApplication.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + REPLACED
                + "': Write '"
                + OperatonSkipLockedApplication.KEY
                + "' instead."),
            () -> "expected the hint which names the adapter's key but got:\n"
                + message);
      });

  @Test
  public void theKeyOfOperatonsExtensionNamesTheAdaptersKey() {
    // never runs, because the start fails as expected
  }

}
