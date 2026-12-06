package io.vanillabp.operaton.quarkus.skiplocked;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.operaton.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.operaton.quarkus.runtime.OperatonQuarkusEngineRegistry;
import jakarta.inject.Inject;

/**
 * Without <code>job-executor.acquire-with-skip-locked</code> the engine on Quarkus fetches its
 * jobs with the plain query, the default of the engine.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class OperatonSkipLockedKeyNotSetTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> OperatonSkipLockedApplication.archive("not-set"));

  @Inject
  OperatonQuarkusEngineRegistry engineRegistry;

  @Test
  public void theEngineKeepsItsDefault() {

    final var configuration = (ProcessEngineConfigurationImpl) engineRegistry
        .engineFor("c7")
        .getProcessEngine()
        .getProcessEngineConfiguration();
    Assertions.assertFalse(configuration.isJobExecutorAcquireWithSkipLocked());

  }

}
