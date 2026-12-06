package io.vanillabp.operaton.quarkus.deployment;

import java.util.ArrayList;

import io.quarkus.arc.deployment.AdditionalBeanBuildItem;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.ConfigurationBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.RunTimeConfigBuilderBuildItem;
import io.quarkus.deployment.builditem.StaticInitConfigBuilderBuildItem;
import io.vanillabp.integration.deployment.pipeline.VanillaBpAdapterDeploymentServiceBuildItem;
import io.vanillabp.integration.deployment.processservice.VanillaBpMigratableProcessServiceBuildItem;
import io.vanillabp.operaton.OperatonAdapter;
import io.vanillabp.operaton.quarkus.runtime.OperatonAdapterProducer;
import io.vanillabp.operaton.quarkus.runtime.OperatonEngineProducer;
import io.vanillabp.operaton.quarkus.runtime.OperatonQuarkusAdditionalKeys;
import io.vanillabp.operaton.quarkus.runtime.OperatonQuarkusKeysOfOtherAdapters;
import io.vanillabp.operaton.quarkus.runtime.OperatonStartupObserver;
import io.vanillabp.operaton.quarkus.runtime.VanillaBpOperatonProperties;

/**
 * Quarkus extension of the VanillaBP Operaton adapter (embedded plain engine, JVM mode
 * only). It announces the adapter type, its process-service bean and its
 * deployment-service bean to the VanillaBP Quarkus integration. It also registers the
 * engine producer and the startup observer. The observer forces the engines to be built
 * at boot, and with them the configuration to be validated.
 * <p>
 * The module has no build-time configuration of its own. A build-time mapping with the prefix
 * <code>vanillabp</code>, even an empty one, would make Quarkus ignore every key below
 * <code>vanillabp</code>, and a typo there would no longer end the start. See decision 74 in the
 * Camunda 7 adapter's DECISIONS.md.
 * <p>
 * The class is public because it is the only class this published module has. Javadoc refuses
 * to build the documentation of a module without a public class, and every jar on Maven Central
 * needs its documentation.
 */
public class OperatonIntegrationProcessor {

  private static final String FEATURE = "vanillabp-operaton";

  /**
   * Quarkus builds the processor itself while it builds the application. It holds nothing.
   */
  public OperatonIntegrationProcessor() {

  }

  /**
   * Builds the {@link VanillaBpMigratableProcessServiceBuildItem}. The VanillaBP Quarkus
   * integration uses it to find the process-service bean of the Operaton adapter.
   *
   * @param featureProducer Feature build-item producer used to register the extension
   * @return The {@link VanillaBpMigratableProcessServiceBuildItem}
   */
  @BuildStep
  VanillaBpMigratableProcessServiceBuildItem buildProcessServices(
      final BuildProducer<FeatureBuildItem> featureProducer) {

    featureProducer.produce(new FeatureBuildItem(FEATURE));

    return VanillaBpMigratableProcessServiceBuildItem
        .builder()
        .adapterType(OperatonAdapter.ADAPTER_TYPE)
        // the VanillaBP extension registers the announced bean class. So it has to
        // be the producer, not the core process-service class
        .migratableProcessServiceBeanClass(OperatonAdapterProducer.class.getName())
        .build();

  }

  /**
   * Builds the {@link VanillaBpAdapterDeploymentServiceBuildItem}. The VanillaBP Quarkus
   * integration uses it to find the deployment-service bean of the Operaton adapter. The
   * platform's runtime deployment pipeline uses that bean (readBpmn &rarr; prepareBpmn
   * &rarr; wireBpmn &rarr; deployResources &rarr; startWorkflowProcessing).
   *
   * @return The {@link VanillaBpAdapterDeploymentServiceBuildItem}
   */
  @BuildStep
  VanillaBpAdapterDeploymentServiceBuildItem buildDeploymentServices() {

    return VanillaBpAdapterDeploymentServiceBuildItem
        .builder()
        .adapterType(OperatonAdapter.ADAPTER_TYPE)
        .deploymentServiceBeanClass(OperatonAdapterProducer.class.getName())
        .build();

  }

  /**
   * Registers the other runtime beans: the engine producer (one embedded engine per
   * configured adapter id) and the startup observer which forces it at boot.
   *
   * @return The bean registration build item
   */
  @BuildStep
  AdditionalBeanBuildItem registerEngineProducer() {

    // the VanillaBP extension registers the process-service and deployment-service
    // producers through the build items above. Only the other beans are registered
    // here
    return AdditionalBeanBuildItem
        .builder()
        .addBeanClass(OperatonEngineProducer.class)
        .addBeanClass(OperatonStartupObserver.class)
        .setUnremovable()
        .build();

  }

  /**
   * Keeps the engine customizers of an extension alive. Nothing in the application
   * injects them. The engine holder looks them up while it builds its engine. And ArC
   * removes beans which nobody injects.
   *
   * @return What must not be removed
   */
  @BuildStep
  io.quarkus.arc.deployment.UnremovableBeanBuildItem keepEngineCustomizers() {

    return io.quarkus.arc.deployment.UnremovableBeanBuildItem
        .beanTypes(io.vanillabp.operaton.engine.OperatonEngineCustomizer.class);

  }

  /**
   * Keeps the engine plugins of the application alive, for the same reason as the engine
   * customizers. Without this a plugin bean was removed without a word, and the engine was
   * built without it. {@code OperatonPluginChangingAnAdapterSettingTest} has such a bean.
   *
   * @return What must not be removed
   */
  @BuildStep
  io.quarkus.arc.deployment.UnremovableBeanBuildItem keepEnginePlugins() {

    return io.quarkus.arc.deployment.UnremovableBeanBuildItem
        .beanTypes(org.operaton.bpm.engine.impl.cfg.ProcessEnginePlugin.class);

  }

  /**
   * Lets the check for unknown keys accept the keys a fork declares in files of its own. Without
   * it a declared key would end the start like a typo, because no mapping covers it. The runtime
   * configuration is the one which checks the keys below <code>vanillabp</code>. The builder takes
   * part in the configuration of static init as well, so the declared keys pass there too, should
   * that configuration ever check them. See decision 72 in the Camunda 7 adapter's DECISIONS.md.
   *
   * @param staticInit Producer for the builder of the static-init configuration
   * @param runTime Producer for the builder of the runtime configuration
   */
  @BuildStep
  void acceptAdditionalKeys(
      final BuildProducer<StaticInitConfigBuilderBuildItem> staticInit,
      final BuildProducer<RunTimeConfigBuilderBuildItem> runTime) {

    staticInit.produce(new StaticInitConfigBuilderBuildItem(OperatonQuarkusAdditionalKeys.class));
    runTime.produce(new RunTimeConfigBuilderBuildItem(OperatonQuarkusAdditionalKeys.class));

  }

  /**
   * Hands the keys of every mapping below <code>vanillabp</code> to the runtime. In an
   * application with two adapters, the mappings of both together decide which keys are known. So
   * a key of this adapter below the id of an adapter of another type passes the check for unknown
   * keys. The engine producer ends the start for such a key, unless another mapping reads it as
   * well. Only the build knows the mappings of every extension, so the patterns are taken here.
   * See decision 74 in the Camunda 7 adapter's DECISIONS.md.
   *
   * @param configuration What the build knows about the configuration
   * @param recorder Where the patterns go
   */
  @BuildStep
  @Record(ExecutionTime.RUNTIME_INIT)
  void rememberTheKeysEachMappingReads(
      final ConfigurationBuildItem configuration,
      final OperatonQuarkusKeysOfOtherAdapters recorder) {

    final var keysOfThisAdapter = new ArrayList<String>();
    final var keysOfOtherParts = new ArrayList<String>();
    for (final var mapping : configuration
        .getReadResult()
        .getAllMappings()) {
      final var prefix = mapping.getPrefix();
      if (!"vanillabp".equals(prefix) && !prefix.startsWith("vanillabp.")) {
        continue;
      }
      final var keys = io.smallrye.config.ConfigMappings
          .getProperties(mapping)
          .keySet();
      if (mapping.getType() == VanillaBpOperatonProperties.class) {
        keysOfThisAdapter.addAll(keys);
      } else {
        keysOfOtherParts.addAll(keys);
      }
    }
    recorder.rememberTheKeysEachMappingReads(keysOfThisAdapter, keysOfOtherParts);

  }

}
