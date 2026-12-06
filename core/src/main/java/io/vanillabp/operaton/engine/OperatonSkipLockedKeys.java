package io.vanillabp.operaton.engine;

import java.util.List;

import org.operaton.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.operaton.bpm.engine.impl.jobexecutor.JobExecutor;

/**
 * The key <code>vanillabp.adapters.&lt;id&gt;.job-executor.acquire-with-skip-locked</code>. It
 * switches on a setting which Operaton's job executor has and the Camunda 7 engine lacks:
 * <code>jobExecutorAcquireWithSkipLocked</code>. With it, the query which fetches the jobs locks
 * the rows it reads and skips the rows which another engine has locked at that moment
 * (<code>FOR UPDATE SKIP LOCKED</code>). Several engines on one database then fetch different
 * jobs instead of the same ones, and fewer of their attempts to lock a job fail.
 * <p>
 * Operaton skips only non-exclusive jobs, those modelled with
 * <code>operaton:exclusive="false"</code>. It fetches the exclusive jobs first, with the plain
 * query, and fills the rest of a cycle with non-exclusive jobs. Every asynchronous continuation
 * and every timer is exclusive unless the model says otherwise.
 * <p>
 * The default is <code>false</code>, as in the engine. The plain query is the one VanillaBP is
 * built and tested with on every database, so leaving it is a choice the application writes down.
 * <p>
 * The Camunda 7 adapter does not know this setting, and the code of this repository comes from
 * there. So the key lives in this file of its own, see {@link OperatonAdditionalKeys}. The adapter
 * finds it through a line in <code>META-INF/services</code> of each platform module, Spring Boot
 * and Quarkus.
 */
public final class OperatonSkipLockedKeys implements OperatonAdditionalKeys {

  /** The name of the key below <code>vanillabp.adapters.&lt;id&gt;.</code>. */
  public static final String ACQUIRE_WITH_SKIP_LOCKED = "job-executor.acquire-with-skip-locked";

  /**
   * {@link java.util.ServiceLoader} builds the class through this constructor.
   */
  public OperatonSkipLockedKeys() {

  }

  @Override
  public List<OperatonAdditionalKey> keys() {

    return List.of(OperatonAdditionalKey.ofBoolean(ACQUIRE_WITH_SKIP_LOCKED));

  }

  @Override
  public void applyTo(
      final OperatonAdditionalSettings settings,
      final ProcessEngineConfigurationImpl configuration,
      final JobExecutor jobExecutor) {

    configuration.setJobExecutorAcquireWithSkipLocked(settings
        .booleanOf(ACQUIRE_WITH_SKIP_LOCKED)
        .orElse(false));

  }

}
