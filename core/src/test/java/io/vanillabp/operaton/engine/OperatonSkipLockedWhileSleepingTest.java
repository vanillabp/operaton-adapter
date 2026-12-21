package io.vanillabp.operaton.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.operaton.bpm.engine.ProcessEngine;
import org.operaton.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.operaton.bpm.engine.impl.cfg.StandaloneProcessEngineConfiguration;
import org.operaton.bpm.engine.impl.jobexecutor.JobExecutor;
import org.operaton.bpm.engine.variable.Variables;
import org.operaton.bpm.model.bpmn.Bpmn;
import org.operaton.bpm.model.bpmn.BpmnModelInstance;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * <code>job-executor.acquire-with-skip-locked</code> together with
 * <code>sleep-until-something-is-due</code>, on a real engine on H2 whose job executor sleeps.
 * <p>
 * With the key on, Operaton 2.2 fetches the jobs in two queries. The first one fetches exclusive
 * jobs, the engine's default for every asynchronous continuation and every timer, and it skips
 * nothing. The second one fills the rest of the cycle with non-exclusive jobs, modelled with
 * <code>operaton:exclusive="false"</code>, and only this one ends in
 * <code>FOR UPDATE SKIP LOCKED</code>. H2 knows that clause, so the engine sends the same statement
 * here as on PostgreSQL.
 * <p>
 * The tests show three things. The sleep still wakes the executor for a timer when it is due. A
 * non-exclusive job whose row another transaction locks does not stop the executor: the query
 * skips it and the other jobs run. Another engine on the same database holds such a lock while it
 * fetches its own jobs. Here a plain JDBC connection plays that engine. And the same lock holds
 * back every job without the key, and with the key where the jobs are exclusive.
 * <p>
 * A skipped job is no lost race in the eyes of the engine. So the cycle which skipped it counts as
 * a cycle which found nothing, and the executor sleeps until the next due date or until a
 * transaction which writes a job wakes it. In a cluster that is right, because the engine which
 * locked the row runs the job. The test wakes the executor by starting a workflow, because its
 * stand-in for the other engine gives the job up instead.
 */
@ExtendWith(SuppressOutputExtension.class)
@SuppressOutputExtension.SuppressBackgroundOutput
public class OperatonSkipLockedWhileSleepingTest {

  private static final String WORKER = "ASkipLockedWorker";

  private static final String NON_EXCLUSIVE_WORKER = "ANonExclusiveSkipLockedWorker";

  private static final String SLEEPER = "ASkipLockedSleeper";

  /**
   * How long a test waits for the jobs to run, before it says that they never will. Nothing is
   * measured against it, so it is used up only when a test fails.
   */
  private static final long PATIENCE = 30000;

  /**
   * How long a test holds the lock of a row and watches that no job runs.
   * It is several times H2's lock timeout of one second, so the acquisition tries more than once.
   */
  private static final long WHILE_THE_ROW_IS_LOCKED = 3000;

  private ProcessEngine processEngine;

  private JobExecutor jobExecutor;

  private String databaseUrl;

  /** The names of the jobs which ran, in the order they ran. */
  private final List<String> ranInThisOrder = new CopyOnWriteArrayList<>();

  /** When each job ran, in the same order. */
  private final List<Long> ranAt = new CopyOnWriteArrayList<>();

  private volatile CountDownLatch jobsToRun;

  /** What the models call when one of their jobs runs. */
  public final class Recorder {

    /**
     * Notes that a job ran.
     *
     * @param name The name the workflow was started with
     */
    public void record(
        final String name) {

      ranInThisOrder.add(name);
      ranAt.add(System.currentTimeMillis());
      jobsToRun.countDown();

    }

  }

  @AfterEach
  public void closeTheEngine() {

    if (jobExecutor != null) {
      jobExecutor.shutdown();
    }
    if (processEngine != null) {
      processEngine.close();
    }

  }

  private static BpmnModelInstance aWorkflowWithAJobWhichIsDueNow(
      final String processId,
      final boolean exclusive) {

    return Bpmn
        .createExecutableProcess(processId)
        .startEvent()
        .serviceTask()
        .operatonAsyncBefore()
        .operatonExclusive(exclusive)
        .operatonExpression("${recorder.record(name)}")
        .endEvent()
        .done();

  }

  private static BpmnModelInstance aWorkflowWithATimer() {

    return Bpmn
        .createExecutableProcess(SLEEPER)
        .startEvent()
        .intermediateCatchEvent()
        .timerWithDuration("${duration}")
        .serviceTask()
        .operatonExpression("${recorder.record(name)}")
        .endEvent()
        .done();

  }

  /**
   * Builds an engine whose job executor sleeps until something is due, with the adapter's own
   * code for every key, and deploys both models. The job executor
   * does not run yet.
   */
  private void aSleepingEngine(
      final String name,
      final boolean acquireWithSkipLocked,
      final int expectedJobs) {

    jobsToRun = new CountDownLatch(expectedJobs);
    databaseUrl = "jdbc:h2:mem:%s;DB_CLOSE_DELAY=-1".formatted(name);
    final var h2 = new JdbcDataSource();
    h2.setURL(databaseUrl);

    final var properties = new OperatonEngineProperties();
    properties.setSleepUntilSomethingIsDue(true);
    final var settings = properties.getJobExecutor();
    // the key is read as text, the way both platforms hand it over
    final var skipLocked = OperatonAdditionalSettings
        .read(
            name, List.of(new OperatonSkipLockedKeys()), key -> key.endsWith(
                OperatonSkipLockedKeys.ACQUIRE_WITH_SKIP_LOCKED)
                    ? Optional.of(Boolean.toString(acquireWithSkipLocked))
                    : Optional.empty());
    OperatonJobExecutorSettings.validate(name, settings, skipLocked);

    final var executor = new OperatonSleepingJobExecutor(name);
    OperatonJobExecutorSettings.applyThreadPoolTo(executor, settings);

    final var configuration = new StandaloneProcessEngineConfiguration();
    configuration.setProcessEngineName(name);
    configuration.setBeans(Map.of("recorder", new Recorder()));
    configuration.setDataSource(h2);
    configuration.setDatabaseSchemaUpdate("create-drop");
    configuration.setHistoryTimeToLive("P180D");
    configuration.setEnsureJobDueDateNotNull(true);
    configuration.setJobExecutorActivate(false);
    configuration.setJobExecutor(executor);
    OperatonJobExecutorSleep.applyTo(name, configuration, properties);
    OperatonJobExecutorSettings.applyTo(configuration, executor, settings);
    skipLocked.applyTo(configuration, executor);

    processEngine = configuration.buildProcessEngine();
    final var built = (ProcessEngineConfigurationImpl) processEngine.getProcessEngineConfiguration();
    assertEquals(acquireWithSkipLocked, built.isJobExecutorAcquireWithSkipLocked(), "the key should reach the engine");
    assertTrue(built.isJobExecutorAcquireByDueDate(), "the sleep should order the jobs by due date");
    jobExecutor = built.getJobExecutor();

    processEngine
        .getRepositoryService()
        .createDeployment()
        .addModelInstance("worker.bpmn", aWorkflowWithAJobWhichIsDueNow(WORKER, true))
        .addModelInstance("non-exclusive-worker.bpmn", aWorkflowWithAJobWhichIsDueNow(NON_EXCLUSIVE_WORKER, false))
        .addModelInstance("sleeper.bpmn", aWorkflowWithATimer())
        .deploy();

  }

  private void startAWorker(
      final String name) {

    startAWorker(WORKER, name);

  }

  private void startAWorker(
      final String processId,
      final String name) {

    processEngine
        .getRuntimeService()
        .startProcessInstanceByKey(processId, Variables.putValue("name", name));

  }

  private String theJobOf(
      final String name) {

    final var instance = processEngine
        .getRuntimeService()
        .createProcessInstanceQuery()
        .variableValueEquals("name", name)
        .singleResult();
    return processEngine
        .getManagementService()
        .createJobQuery()
        .processInstanceId(instance.getId())
        .singleResult()
        .getId();

  }

  /**
   * Locks the row of a job the way another engine does while it fetches: in a transaction which
   * is still open. The caller ends the transaction by closing the connection.
   */
  private Connection aTransactionWhichLocks(
      final String jobId) throws SQLException {

    final var connection = DriverManager.getConnection(databaseUrl);
    connection.setAutoCommit(false);
    try (var statement = connection.prepareStatement("SELECT ID_ FROM ACT_RU_JOB WHERE ID_ = ? FOR UPDATE")) {
      statement.setString(1, jobId);
      try (var rows = statement.executeQuery()) {
        assertTrue(rows.next(), "the job to lock should exist");
      }
    }
    return connection;

  }

  private void waitForTheJobs() throws InterruptedException {

    assertTrue(
        jobsToRun.await(PATIENCE, TimeUnit.MILLISECONDS),
        () -> "only these jobs ran within %d ms: %s".formatted(PATIENCE, ranInThisOrder));

  }

  @Test
  @DisplayName("with skip locked and the sleep on, a job which is due runs at once and a timer when it is due")
  public void aJobAndATimerRunWhileTheEngineSleeps() throws InterruptedException {

    final var timer = Duration.ofSeconds(2);
    aSleepingEngine("operaton-skip-locked-while-sleeping", true, 2);
    // read before the timer is written, so its due date is at least this plus the timer
    final var timerWritten = System.currentTimeMillis();
    processEngine
        .getRuntimeService()
        .startProcessInstanceByKey(SLEEPER, Variables
            .putValue("name", "timer")
            .putValue("duration", timer.toString()));
    startAWorker("due-now");

    jobExecutor.start();
    waitForTheJobs();

    assertEquals(List.of("due-now", "timer"), ranInThisOrder);
    assertTrue(
        ranAt.get(1) >= timerWritten + timer.toMillis(),
        () -> "the timer ran %d ms after it was written, which is before it was due"
            .formatted(ranAt.get(1) - timerWritten));

  }

  @Test
  @DisplayName("a non-exclusive job whose row another transaction locks is skipped, and the other jobs run")
  public void aLockedNonExclusiveJobIsSkippedAndTheOthersRun() throws Exception {

    aSleepingEngine("operaton-skip-locked-row", true, 2);
    startAWorker(NON_EXCLUSIVE_WORKER, "locked");
    startAWorker(NON_EXCLUSIVE_WORKER, "free-1");
    startAWorker(NON_EXCLUSIVE_WORKER, "free-2");

    try (var otherEngine = aTransactionWhichLocks(theJobOf("locked"))) {
      jobExecutor.start();
      waitForTheJobs();
      assertEquals(Set.of("free-1", "free-2"), Set.copyOf(ranInThisOrder));
      // the other engine gives up its transaction without taking the job
      otherEngine.rollback();
    }

    jobsToRun = new CountDownLatch(2);
    startAWorker(NON_EXCLUSIVE_WORKER, "wakes-the-executor");
    waitForTheJobs();

    assertEquals(
        Set.of("free-1", "free-2", "locked", "wakes-the-executor"),
        Set.copyOf(ranInThisOrder));

  }

  @Test
  @DisplayName("without skip locked, no job runs while another transaction locks the row of one")
  public void withoutSkipLockedTheLockedRowHoldsEveryJob() throws Exception {

    theLockedRowHoldsEveryJob("operaton-without-skip-locked-row", false, NON_EXCLUSIVE_WORKER);

  }

  @Test
  @DisplayName("with skip locked, an exclusive job is not skipped, so its locked row holds every job")
  public void anExclusiveJobIsNotSkipped() throws Exception {

    theLockedRowHoldsEveryJob("operaton-skip-locked-exclusive-row", true, WORKER);

  }

  /**
   * Locks the row of one of three jobs, and shows that no job runs as long as the lock is held.
   * The engine reads the locked row as well. It then waits for the lock when it writes its own
   * lock owner into the row, and gives up after H2's lock timeout. Once the lock is gone, every
   * job runs. A failed acquisition is no cycle which found nothing, so the sleep does not hold
   * them back.
   */
  private void theLockedRowHoldsEveryJob(
      final String name,
      final boolean acquireWithSkipLocked,
      final String processId) throws Exception {

    aSleepingEngine(name, acquireWithSkipLocked, 3);
    startAWorker(processId, "locked");
    startAWorker(processId, "free-1");
    startAWorker(processId, "free-2");

    try (var otherEngine = aTransactionWhichLocks(theJobOf("locked"))) {
      jobExecutor.start();
      Thread.sleep(WHILE_THE_ROW_IS_LOCKED);
      assertEquals(List.of(), ranInThisOrder);
      otherEngine.rollback();
    }

    waitForTheJobs();
    assertEquals(Set.of("free-1", "free-2", "locked"), Set.copyOf(ranInThisOrder));

  }

}
