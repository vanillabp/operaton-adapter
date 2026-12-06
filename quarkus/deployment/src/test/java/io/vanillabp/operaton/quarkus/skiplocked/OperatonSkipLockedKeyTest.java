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
 * <code>job-executor.acquire-with-skip-locked: true</code> reaches the engine on Quarkus, although
 * the mapping of the adapter does not know the key.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class OperatonSkipLockedKeyTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> OperatonSkipLockedApplication.archive("on"));

  @Inject
  OperatonQuarkusEngineRegistry engineRegistry;

  @Test
  public void theValueReachesTheEngine() {

    final var configuration = (ProcessEngineConfigurationImpl) engineRegistry
        .engineFor("c7")
        .getProcessEngine()
        .getProcessEngineConfiguration();
    Assertions.assertTrue(configuration.isJobExecutorAcquireWithSkipLocked());

  }

}
