package io.vanillabp.operaton.quarkus;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.operaton.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.operaton.bpm.engine.impl.jobexecutor.DefaultJobExecutor;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.operaton.engine.OperatonApplicationJobExecutor;
import io.vanillabp.operaton.quarkus.runtime.OperatonQuarkusEngineRegistry;
import io.vanillabp.operaton.quarkus.sample.TestAggregate;
import io.vanillabp.operaton.quarkus.sample.TestAggregatePersistence;
import io.vanillabp.operaton.quarkus.sample.TestWorkflowService;
import jakarta.inject.Inject;

/**
 * Without a key below <code>vanillabp.adapters.&lt;id&gt;.job-executor</code>, the job executor on
 * Quarkus has the settings of the one the engine builds itself, its {@link DefaultJobExecutor}: 3
 * core threads, 10 at most and a queue of 3, and the engine's defaults for fetching and order. Only
 * the class loader of the jobs differs, see {@link OperatonApplicationJobExecutor}.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class OperatonJobExecutorDefaultsTest {

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(TestAggregate.class)
          .addClass(TestAggregatePersistence.class)
          .addClass(TestWorkflowService.class)
          .addAsResource("job-executor-keys/defaults.yaml", "application.yaml")
          .addAsResource("c7-test/processes/test-process.bpmn", "c7-test/processes/test-process.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"));

  @Inject
  OperatonQuarkusEngineRegistry engineRegistry;

  @Test
  public void withoutAKeyTheEngineBuildsItsOwnJobExecutor() {

    final var configuration = (ProcessEngineConfigurationImpl) engineRegistry
        .engineFor("c7")
        .getProcessEngine()
        .getProcessEngineConfiguration();
    final var jobExecutor = configuration.getJobExecutor();
    Assertions.assertEquals(OperatonApplicationJobExecutor.class, jobExecutor.getClass());
    final var pool = (DefaultJobExecutor) jobExecutor;
    Assertions.assertEquals(3, pool.getCorePoolSize());
    Assertions.assertEquals(10, pool.getMaxPoolSize());
    Assertions.assertEquals(3, pool.getQueueSize());
    Assertions.assertEquals(3, jobExecutor.getMaxJobsPerAcquisition());
    Assertions.assertEquals(300000, jobExecutor.getLockTimeInMillis());
    Assertions.assertEquals(5000, jobExecutor.getWaitTimeInMillis());
    Assertions.assertFalse(configuration.isJobExecutorAcquireByPriority());
    Assertions.assertFalse(configuration.isJobExecutorPreferTimerJobs());
    Assertions.assertEquals(Long.MIN_VALUE, configuration.getJobExecutorPriorityRangeMin());
    Assertions.assertEquals(Long.MAX_VALUE, configuration.getJobExecutorPriorityRangeMax());

  }

}
