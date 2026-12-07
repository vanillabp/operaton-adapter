package io.vanillabp.operaton.springboot.skiplocked;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.operaton.bpm.engine.impl.cfg.ProcessEngineConfigurationImpl;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import io.vanillabp.integration.processservice.SpringBootMigrationAdapterAutoConfiguration;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;
import io.vanillabp.integration.workflowmodule.WorkflowModuleAutoConfiguration;
import io.vanillabp.operaton.engine.OperatonSkipLockedKeys;
import io.vanillabp.operaton.springboot.OperatonAdapterConfiguration;
import io.vanillabp.operaton.springboot.engine.OperatonEngineHolder;
import io.vanillabp.operaton.springboot.processservice.OperatonProcessServiceConfiguration;

/**
 * <code>vanillabp.adapters.&lt;id&gt;.job-executor.acquire-with-skip-locked</code> on a booted Spring
 * Boot application. The test adds no line to <code>META-INF/services</code>: the adapter finds
 * {@link OperatonSkipLockedKeys} through the line <code>core</code> brings, as an application does.
 */
@ExtendWith(SuppressOutputExtension.class)
public class OperatonSkipLockedKeyTest {

  private static final String KEY = "vanillabp.adapters.c7."
      + OperatonSkipLockedKeys.ACQUIRE_WITH_SKIP_LOCKED;

  private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
      .withInitializer(new ConfigDataApplicationContextInitializer())
      .withConfiguration(
          AutoConfigurations.of(
              org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration.class,
              org.springframework.boot.jdbc.autoconfigure.DataSourceTransactionManagerAutoConfiguration.class,
              OperatonAdapterConfiguration.class,
              OperatonProcessServiceConfiguration.class,
              WorkflowModuleAutoConfiguration.class,
              SpringBootMigrationAdapterAutoConfiguration.class));

  private static ProcessEngineConfigurationImpl engineConfigurationOf(
      final AssertableApplicationContext context) {

    return (ProcessEngineConfigurationImpl) context
        .getBean(OperatonEngineHolder.class)
        .getProcessEngine()
        .getProcessEngineConfiguration();

  }

  private static String messagesOf(
      final Throwable failure) {

    final var messages = new StringBuilder();
    for (var cause = failure; cause != null; cause = cause.getCause()) {
      messages
          .append(cause.getMessage())
          .append('\n');
    }
    return messages.toString();

  }

  @Test
  @DisplayName("true reaches the engine")
  public void trueReachesTheEngine() {

    contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:operaton-skip-locked-on;DB_CLOSE_DELAY=-1",
            KEY
                + "=true")
        .run(context -> {

          Assertions.assertNull(context.getStartupFailure(), "context should start");
          Assertions.assertTrue(engineConfigurationOf(context).isJobExecutorAcquireWithSkipLocked());

        });

  }

  @Test
  @DisplayName("without the key the engine keeps its default, the plain query")
  public void withoutTheKeyTheEngineKeepsItsDefault() {

    contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:operaton-skip-locked-not-set;DB_CLOSE_DELAY=-1")
        .run(context -> {

          Assertions.assertNull(context.getStartupFailure(), "context should start");
          Assertions.assertFalse(engineConfigurationOf(context).isJobExecutorAcquireWithSkipLocked());

        });

  }

  @Test
  @DisplayName("a wrong value ends the start and says what to write")
  public void aWrongValueEndsTheStart() {

    contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:operaton-skip-locked-wrong;DB_CLOSE_DELAY=-1",
            KEY
                + "=maybe")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = messagesOf(context.getStartupFailure());
          Assertions.assertTrue(message.contains("'"
              + KEY
              + "' is 'maybe'. Write true or false."), message);

        });

  }

  @Test
  @DisplayName("the key of Operaton's starter ends the start and names the adapter's key")
  public void theKeyOfOperatonsStarterNamesTheAdaptersKey() {

    final var replaced = "operaton.bpm.job-executor-acquire-with-skip-locked";
    contextRunner
        .withPropertyValues(
            "spring.config.location=classpath:application.yaml",
            "spring.datasource.url=jdbc:h2:mem:operaton-skip-locked-starter-key;DB_CLOSE_DELAY=-1",
            replaced
                + "=true")
        .run(context -> {

          Assertions.assertNotNull(context.getStartupFailure(), "the start should end");
          final var message = messagesOf(context.getStartupFailure());
          Assertions.assertTrue(message.contains("'"
              + replaced
              + "': Write '"
              + KEY
              + "' instead."), message);

        });

  }

}
