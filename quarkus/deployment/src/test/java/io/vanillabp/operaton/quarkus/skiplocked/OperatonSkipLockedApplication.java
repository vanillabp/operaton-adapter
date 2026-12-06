package io.vanillabp.operaton.quarkus.skiplocked;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;

import io.vanillabp.operaton.engine.OperatonSkipLockedKeys;
import io.vanillabp.operaton.quarkus.sample.TestAggregate;
import io.vanillabp.operaton.quarkus.sample.TestAggregatePersistence;
import io.vanillabp.operaton.quarkus.sample.TestWorkflowService;

/**
 * The application of the tests of <code>job-executor.acquire-with-skip-locked</code> on Quarkus.
 * Its archive names no implementation of the additional keys in <code>META-INF/services</code>.
 * The adapter has to find {@link OperatonSkipLockedKeys} through the line its runtime module
 * brings, the same way an application finds it.
 */
final class OperatonSkipLockedApplication {

  static final String KEY = "vanillabp.adapters.c7."
      + OperatonSkipLockedKeys.ACQUIRE_WITH_SKIP_LOCKED;

  private OperatonSkipLockedApplication() {
  }

  /**
   * The archive of the application.
   *
   * @param configuration The configuration file below <code>skip-locked/</code>, without
   *          <code>.yaml</code>. The key is written there and not with {@code overrideConfigKey},
   *          because Quarkus checks the keys of a file for unknown ones and those of an override
   *          not
   * @return The archive
   */
  static JavaArchive archive(
      final String configuration) {

    return ShrinkWrap
        .create(JavaArchive.class)
        .addClass(TestAggregate.class)
        .addClass(TestAggregatePersistence.class)
        .addClass(TestWorkflowService.class)
        .addClass(OperatonSkipLockedApplication.class)
        .addAsResource("skip-locked/%s.yaml".formatted(configuration), "application.yaml")
        .addAsResource("c7-test/processes/test-process.bpmn", "c7-test/processes/test-process.bpmn")
        .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module");

  }

  /** The messages of what a refused boot threw, one per line. */
  static String messagesOf(
      final Throwable throwable) {

    final var messages = new StringBuilder();
    for (var cause = throwable; cause != null; cause = cause.getCause() == cause
        ? null
        : cause.getCause()) {
      messages
          .append(cause.getMessage())
          .append('\n');
    }
    return messages.toString();

  }

}
