package io.vanillabp.operaton.quarkus;

import org.jboss.shrinkwrap.api.ShrinkWrap;
import org.jboss.shrinkwrap.api.spec.JavaArchive;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.RegisterExtension;

import io.quarkus.test.QuarkusExtensionTest;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.operaton.quarkus.sample.TestAggregate;
import io.vanillabp.operaton.quarkus.sample.TestAggregatePersistence;
import io.vanillabp.operaton.quarkus.sample.TestWorkflowService;

/**
 * A value of the wrong type below <code>vanillabp.adapters.&lt;id&gt;.job-executor</code> ends the
 * start on Quarkus. Quarkus' own configuration names the key, so the adapter adds nothing.
 */
@ExtendWith(SuppressOutputExtension.class)
public class OperatonJobExecutorWrongTypeTest {

  private static final String MAX_JOBS = "vanillabp.adapters.c7.job-executor.max-jobs-per-acquisition";

  @RegisterExtension
  static final QuarkusExtensionTest extensionTest = new QuarkusExtensionTest()
      .setArchiveProducer(() -> ShrinkWrap
          .create(JavaArchive.class)
          .addClass(TestAggregate.class)
          .addClass(TestAggregatePersistence.class)
          .addClass(TestWorkflowService.class)
          .addAsResource("job-executor-keys/defaults.yaml", "application.yaml")
          .addAsResource("c7-test/processes/test-process.bpmn", "c7-test/processes/test-process.bpmn")
          .addAsResource("workflow-module-descriptor/workflow-module", "META-INF/workflow-module"))
      .overrideConfigKey(MAX_JOBS, "three")
      .assertException(throwable -> {
        final var message = OperatonBootFailure.messagesOf(throwable);
        Assertions.assertTrue(message.contains(MAX_JOBS), () -> "the key should be named:\n"
            + message);
      });

  @Test
  public void aValueOfTheWrongTypeEndsTheStart() {
    // never runs, because the start fails as expected
  }

}
