package io.vanillabp.operaton.quarkus.additionalkeys;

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
public class OperatonAdditionalKeyWrongValueTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> OperatonAdditionalKeysApplication.archive("wrong-value"))
      .assertException(throwable -> {
        final var message = OperatonAdditionalKeysApplication.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + OperatonAdditionalKeysApplication.KEY
                + "' is 'maybe'. Write true or false."),
            () -> "expected the guiding startup failure but got:\n"
                + message);
      });

  @Test
  public void aWrongValueEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
