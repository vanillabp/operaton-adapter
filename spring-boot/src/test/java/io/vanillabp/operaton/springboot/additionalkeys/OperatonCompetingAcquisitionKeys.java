package io.vanillabp.operaton.springboot.additionalkeys;

import java.util.List;

import org.operaton.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.operaton.bpm.engine.impl.jobexecutor.JobExecutor;

import io.vanillabp.operaton.engine.OperatonAdditionalKey;
import io.vanillabp.operaton.engine.OperatonAdditionalKeys;
import io.vanillabp.operaton.engine.OperatonAdditionalSettings;

/**
 * A second fork's key which replaces the same old keys as {@link OperatonExclusiveAcquisitionKeys}.
 * Its own name is different, so only the replaced keys collide. Next to that class it ends the
 * start.
 */
public final class OperatonCompetingAcquisitionKeys implements OperatonAdditionalKeys {

  /** The name of the key below <code>vanillabp.adapters.&lt;id&gt;.</code>. */
  public static final String COMPETING = "job-executor.competing-acquisition";

  /**
   * {@link java.util.ServiceLoader} builds the class through this constructor.
   */
  public OperatonCompetingAcquisitionKeys() {

  }

  @Override
  public List<OperatonAdditionalKey> keys() {

    return List
        .of(OperatonAdditionalKey
            .ofBoolean(COMPETING)
            .replacesStarterKey(OperatonExclusiveAcquisitionKeys.REPLACED_STARTER_KEY)
            .replacesExtensionKey(OperatonExclusiveAcquisitionKeys.REPLACED_EXTENSION_KEY));

  }

  @Override
  public void applyTo(
      final OperatonAdditionalSettings settings,
      final ProcessEngineConfigurationImpl configuration,
      final JobExecutor jobExecutor) {

  }

}
