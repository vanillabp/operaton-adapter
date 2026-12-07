package io.vanillabp.operaton.quarkus.additionalkeys;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * Two forks' keys which replace the same old key end the start on Quarkus, with the same message
 * as on Spring Boot. Each key declares its own name, so only the replaced keys collide.
 */
@ExtendWith(SuppressOutputExtension.class)
public class OperatonKeysReplacingTheSameKeyTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(OperatonAdditionalKeysApplication::archiveWithTwoKeysReplacingTheSameKey)
      .assertException(throwable -> {
        final var message = OperatonAdditionalKeysApplication.messagesOf(throwable);
        Assertions.assertTrue(
            message.contains("The starter key '"
                + OperatonExclusiveAcquisitionKeys.REPLACED_STARTER_KEY
                + "' is replaced by '"
                + OperatonCompetingAcquisitionKeys.COMPETING
                + "' of "
                + OperatonCompetingAcquisitionKeys.class.getName()
                + " and by '"
                + OperatonExclusiveAcquisitionKeys.ACQUIRE_EXCLUSIVE
                + "' of "
                + OperatonExclusiveAcquisitionKeys.class.getName()
                + ". Let only one of them replace it."),
            () -> "expected the guiding startup failure but got:\n"
                + message);
      });

  @Test
  public void twoKeysReplacingTheSameKeyEndTheStart() {
    // never runs, because the start fails as expected
  }

}
