package io.vanillabp.operaton.quarkus.additionalkeys;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The check for unknown keys accepts a key a fork declares below every adapter id. Below an id
 * which is no Operaton adapter nothing reads it, so it ends the start, as on Spring Boot.
 */
@ExtendWith(SuppressOutputExtension.class)
public class OperatonAdditionalKeyOfAnotherAdapterTest {

  private static final String ELSEWHERE = "vanillabp.adapters.elsewhere."
      + OperatonExclusiveAcquisitionKeys.ACQUIRE_EXCLUSIVE;

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> OperatonAdditionalKeysApplication.archive("another-adapter"))
      .assertException(throwable -> {
        final var message = OperatonAdditionalKeysApplication.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("'"
                + ELSEWHERE
                + "': adapter 'elsewhere' is no Operaton adapter, so nothing reads this key."),
            () -> "expected the guiding startup failure but got:\n"
                + message);
        Assertions.assertTrue(message.contains("Write each of them below an Operaton adapter id (c7)"), message);
      });

  @Test
  public void aKeyBelowAnotherAdapterEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
