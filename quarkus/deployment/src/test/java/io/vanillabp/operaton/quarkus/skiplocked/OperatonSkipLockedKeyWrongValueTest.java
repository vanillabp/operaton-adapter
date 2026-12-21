package io.vanillabp.operaton.quarkus.skiplocked;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A wrong value of <code>job-executor.acquire-with-skip-locked</code> ends the start on Quarkus,
 * with the same message as on Spring Boot.
 */
@ExtendWith(SuppressOutputExtension.class)
public class OperatonSkipLockedKeyWrongValueTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> OperatonSkipLockedApplication.archive("wrong-value"))
      .assertException(throwable -> {
        final var message = OperatonSkipLockedApplication.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + OperatonSkipLockedApplication.KEY
                + "' is 'maybe'. Write true or false."),
            () -> "expected the guiding startup failure but got:\n"
                + message);
      });

  @Test
  public void aWrongValueEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
