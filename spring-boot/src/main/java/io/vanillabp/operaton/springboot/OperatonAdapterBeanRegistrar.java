package io.vanillabp.operaton.springboot;

import java.util.LinkedList;
import java.util.List;

import javax.sql.DataSource;

import org.operaton.bpm.engine.ProcessEngine;
import org.operaton.bpm.engine.RepositoryService;
import org.operaton.bpm.engine.RuntimeService;
import org.springframework.beans.factory.BeanRegistrar;
import org.springframework.beans.factory.BeanRegistry;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.transaction.PlatformTransactionManager;

import io.vanillabp.integration.adapter.AdapterBeanRegistrarSupport;
import io.vanillabp.integration.adapter.spi.AdapterConfigurationKeys;
import io.vanillabp.integration.adapter.spi.workflowtask.WorkflowTaskInvoker;
import io.vanillabp.integration.config.EmptySections;
import io.vanillabp.operaton.deployment.OperatonDeploymentService;
import io.vanillabp.operaton.engine.OperatonAdditionalSettings;
import io.vanillabp.operaton.engine.OperatonConfigurationKeys;
import io.vanillabp.operaton.engine.OperatonEngineProperties;
import io.vanillabp.operaton.engine.OperatonInstanceIdentity;
import io.vanillabp.operaton.processservice.OperatonProcessService;
import io.vanillabp.operaton.springboot.engine.OperatonEngineHolder;

/**
 * Registers the beans of the Operaton adapter, per adapter id. Several ids of one BPMS
 * type are the migration scenario, e.g. two embedded engines side by side on separate
 * schemas. For EACH configured adapter id of type {@code operaton} it registers:
 * <ul>
 * <li>one {@link OperatonEngineHolder} bean. It owns THAT id's embedded engine, named
 * <code>vanillabp-operaton-&lt;id&gt;</code>. It also runs the lifecycle of the job
 * executor and, if there is one, of the id's own datasource.</li>
 * <li>one {@link OperatonProcessService} <i>element</i> bean and one
 * {@link OperatonDeploymentService} <i>element</i> bean.</li>
 * <li>named convenience beans {@link ProcessEngine}, {@link RuntimeService} and
 * {@link RepositoryService}.</li>
 * <li>one {@link io.vanillabp.operaton.api.OperatonEngineFacts} bean. An extension of this
 * adapter asks it about the engine it runs in.</li>
 * </ul>
 * It never registers beans of type {@code List<...>}. The platform collects element beans
 * through {@code ObjectProvider.stream()}.
 * <p>
 * The set of ids comes from the runtime configuration. So the beans are registered in
 * code, through {@link BeanRegistrar} and
 * {@link AdapterBeanRegistrarSupport#forEachConfiguredAdapterId}. The adapter id is a
 * CONSTRUCTOR parameter of each instance. Without a configured {@code operaton} adapter id
 * no bean is registered at all. So an application which only has the adapter jar on the
 * classpath gets no {@code ACT_*} tables and no job executor.
 * <p>
 * <b>Startup validation:</b> two embedded engines on one schema share the same engine
 * state. The adapter SPI hook
 * {@code AdapterDeploymentService#validateDistinctAdapterInstances} checks that. It is
 * implemented ONCE, in {@link OperatonDeploymentService}, for both platforms. Adapter ids
 * which share one datasource AND one table prefix fail the boot with a guiding message. An
 * application which provides SEVERAL datasources also has to name the one an adapter id
 * runs on (see {@link #applicationBean}).
 */
public class OperatonAdapterBeanRegistrar implements BeanRegistrar {

  /**
   * Spring Boot builds the class when the auto-configuration imports it. It holds nothing.
   * It reads the adapter ids from the environment while it registers.
   */
  public OperatonAdapterBeanRegistrar() {

  }

  @Override
  public void register(
      final BeanRegistry registry,
      final Environment environment) {

    final var operatonAdapterIds = new LinkedList<String>();
    AdapterBeanRegistrarSupport.forEachConfiguredAdapterId(
        environment,
        OperatonAdapterConfiguration.ADAPTER_TYPE,
        operatonAdapterIds::add);

    // a key of Camunda's Spring Boot starter which nobody reads any more would change
    // nothing, and nobody would notice. So it ends the start, with what to write instead
    if (!operatonAdapterIds.isEmpty()) {
      final var classLoader = OperatonAdapterBeanRegistrar.class.getClassLoader();
      OperatonVersionOneKeys.endTheStartOnStarterKeys(
          OperatonVersionOneKeys.ENGINE_STARTER_NAME,
          operatonAdapterIds,
          propertyNames(environment),
          OperatonVersionOneKeys.webappsModuleIsPresent(classLoader),
          OperatonVersionOneKeys.externalTaskClientIsPresent(classLoader),
          OperatonVersionOneKeys.engineExternalTaskClientIsPresent(classLoader),
          OperatonAdditionalSettings.replacedStarterKeysOf(OperatonAdditionalSettings.load(applicationClassLoader())));
      // the overlay binds the emergency exit. So a value in application.yaml would be
      // taken over by the binding and still change nothing
      io.vanillabp.operaton.wiring.SuspendedProcessDefinitions.refuseTheSwitchSetAsConfiguration(
          whereTheSwitchIsSetAsConfiguration(environment));
    }

    // which keys this adapter reads. The platform ends the start for one of them below the id
    // of another adapter type, also where no id has this type
    final var keysOfThisAdapter = OperatonConfigurationKeys
        .with(OperatonAdditionalSettings.namesOf(OperatonAdditionalSettings.load(applicationClassLoader())));
    registry.registerBean(
        "Operaton_ConfigurationKeys",
        AdapterConfigurationKeys.class,
        spec -> spec.supplier(supplierContext -> keysOfThisAdapter));

    operatonAdapterIds
        .forEach(adapterId -> {

          registry.registerBean(
              "Operaton_Engine_%s".formatted(adapterId),
              OperatonEngineHolder.class,
              spec -> spec.supplier(supplierContext -> {
                final var engineProperties = enginePropertiesFor(environment, adapterId);
                // the application's DEFAULT DataSource and PlatformTransactionManager
                // are asked for only where the engine needs them: for an id which
                // names no datasource bean, or which names the default datasource by
                // its bean name
                return new OperatonEngineHolder(
                    adapterId, engineProperties, () -> applicationBean(supplierContext, DataSource.class,
                        adapterId), () -> applicationBean(supplierContext, PlatformTransactionManager.class,
                            adapterId), supplierContext
                                .bean(WorkflowTaskInvoker.class), supplierContext
                                    .beanProvider(
                                        io.vanillabp.integration.adapter.spi.workflowstart.BpmsInitiatedStartInvoker.class)
                                    .getIfAvailable(), supplierContext
                                        .beanProvider(
                                            io.vanillabp.integration.adapter.spi.workflowend.WorkflowEndedInvoker.class)
                                        .getIfAvailable());
              }));

          registry.registerBean(
              "Operaton_ProcessService_%s".formatted(adapterId),
              OperatonProcessService.class,
              spec -> spec.supplier(supplierContext -> {
                final var engine = engineHolder(supplierContext, adapterId);
                final var processService = new OperatonProcessService<>(
                    adapterId, engine.getRuntimeService(), engine.getTaskService(), engine
                        .getRepositoryService(), engine.getHistoryService(), AdapterBeanRegistrarSupport
                            .collaborators(supplierContext, adapterId));
                // an engine on a datasource of its own commits apart from the
                // application. That makes its deliveries repeatable
                processService.setEngineRunsOnItsOwnDataSource(engine.usesSeparateDataSource());
                // a start reports the version of its process definition. It reads it
                // from the same cache the deliveries of this engine use
                processService.setTaskRegistry(engine.getTaskRegistry());
                processService
                    .setConfiguredTenants(
                        configuredTenantsOf(supplierContext.bean(VanillaBpOperatonProperties.class), adapterId));
                // which serialization format nested shared values are stored in. It is
                // resolved per workflow, with a fallback to the module and the adapter
                final var overlay = supplierContext.bean(VanillaBpOperatonProperties.class);
                processService.setSerializationFormats(
                    (
                        workflowModuleId,
                        bpmnProcessId) -> overlay
                            .serializationFormatFor(adapterId, workflowModuleId, bpmnProcessId));
                engine
                    .getTaskRegistry()
                    .setSerializationFormats(
                        (
                            workflowModuleId,
                            bpmnProcessId) -> overlay
                                .serializationFormatFor(adapterId, workflowModuleId, bpmnProcessId));
                // how long a correlation waits for a subscription. The platform resolves it
                // per message with a fallback to the workflow and the module, the same for
                // every adapter. A negative value is refused here, at the start, and not when the first
                // message is correlated
                final var coreProperties = supplierContext
                    .bean(io.vanillabp.integration.adapter.migration.config.MigrationAdapterProperties.class);
                OperatonProcessService
                    .refuseNegativeMessageTimesToLive(adapterId,
                        coreProperties.messageTimesToLiveWrittenFor(adapterId));
                processService.setMessageTimeToLiveResolver(coreProperties.messageTimeToLiveResolver());
                return processService;
              }));

          registry.registerBean(
              "Operaton_DeploymentService_%s".formatted(adapterId),
              OperatonDeploymentService.class,
              spec -> spec.supplier(supplierContext -> {
                final var engine = engineHolder(supplierContext, adapterId);
                final var deploymentService = new OperatonDeploymentService(
                    adapterId, engine.getRepositoryService(), engine, AdapterBeanRegistrarSupport
                        .collaborators(supplierContext,
                            adapterId), engine.getTaskRegistry(), instanceIdentities(supplierContext));
                deploymentService.setEngineDeliversWorkflowEnded(engine.deliversWorkflowEnded());
                deploymentService.setConfiguredTenants(
                    configuredTenantsOf(supplierContext.bean(VanillaBpOperatonProperties.class), adapterId));
                deploymentService.setIdentityService(
                    engine
                        .getProcessEngine()
                        .getIdentityService());
                // where every version of a workflow module is registered with the job executor
                deploymentService.setManagementService(
                    engine
                        .getProcessEngine()
                        .getManagementService());
                // How many workflows still run on an older version
                deploymentService.setRuntimeService(
                    engine
                        .getProcessEngine()
                        .getRuntimeService());
                deploymentService.setAcceptUnscopedIdentifiers(
                    supplierContext
                        .bean(VanillaBpOperatonProperties.class)
                        .enginePropertiesFor(adapterId)
                        .isAcceptUnscopedIdentifiers());
                // which format a workflow's values travel in, and what this engine's
                // serializers make of them. The startup check reads both
                final var deploymentOverlay = supplierContext.bean(VanillaBpOperatonProperties.class);
                deploymentService.setSerializationFormats(
                    (
                        workflowModuleId,
                        bpmnProcessId) -> deploymentOverlay
                            .serializationFormatFor(adapterId, workflowModuleId, bpmnProcessId));
                deploymentService.setSerializationRoundTrip(
                    io.vanillabp.operaton.sync.OperatonSerializationRoundTrip.of(engine.getProcessEngine()));
                // whether this application serves the listeners somebody modelled. It
                // can be set down to the workflow
                deploymentService.setAllowListenersResolver(
                    (
                        workflowModuleId,
                        bpmnProcessId) -> deploymentOverlay
                            .allowListenersFor(adapterId, workflowModuleId, bpmnProcessId));
                // either the engine resolves Spring beans, and one named like a task definition
                // takes the expression away from the method. Or it does not, and a model which
                // names a bean cannot run. The startup checks ask the context the engine asks
                if (deploymentOverlay
                    .enginePropertiesFor(adapterId)
                    .isBeansInExpressions()) {
                  deploymentService.setClassOfTheBeanNamed(engine::classOfTheBeanNamed);
                } else {
                  deploymentService.setClassOfTheBeanOutOfReach(engine::classOfTheBeanNamed);
                }
                // a key at a level which does not read it would change nothing in silence
                io.vanillabp.operaton.wiring.OperatonListeners.refuseKeysSetAtTaskLevel(
                    adapterId,
                    deploymentOverlay.allowListenersKeysAtTaskLevel(adapterId));
                io.vanillabp.operaton.sync.OperatonSerializationFormats.refuseKeysSetAtTaskLevel(
                    adapterId,
                    deploymentOverlay.serializationFormatKeysAtTaskLevel(adapterId));
                return deploymentService;
              }));

          // what this adapter knows about THIS engine, for an extension which runs in it.
          // One OperatonEngineFacts per adapter id. It is built from what the engine
          // wiring computed anyway, not from a second reading of the configuration
          registry.registerBean(
              "Operaton_EngineFacts_%s".formatted(adapterId),
              io.vanillabp.operaton.api.OperatonEngineFacts.class,
              spec -> spec.supplier(supplierContext -> new io.vanillabp.operaton.api.OperatonEngineFacts(
                  adapterId, AdapterBeanRegistrarSupport
                      .collaborators(supplierContext, adapterId)
                      .scoping(), configuredTenantsOf(
                          supplierContext.bean(VanillaBpOperatonProperties.class), adapterId), engineHolder(
                              supplierContext, adapterId)
                              .getTaskRegistry())));

          // named convenience beans, e.g. for tests and applications integrating
          // with the engine directly (unique by type in single-adapter setups)
          registry.registerBean(
              "Operaton_ProcessEngine_%s".formatted(adapterId),
              ProcessEngine.class,
              spec -> spec.supplier(supplierContext -> engineHolder(supplierContext, adapterId).getProcessEngine()));
          registry.registerBean(
              "Operaton_RuntimeService_%s".formatted(adapterId),
              RuntimeService.class,
              spec -> spec.supplier(supplierContext -> engineHolder(supplierContext, adapterId).getRuntimeService()));
          registry.registerBean(
              "Operaton_RepositoryService_%s".formatted(adapterId),
              RepositoryService.class,
              spec -> spec
                  .supplier(supplierContext -> engineHolder(supplierContext, adapterId).getRepositoryService()));

        });

  }

  private static OperatonEngineHolder engineHolder(
      final BeanRegistry.SupplierContext supplierContext,
      final String adapterId) {

    return supplierContext.bean("Operaton_Engine_%s".formatted(adapterId), OperatonEngineHolder.class);

  }

  /**
   * Binds the adapter id's engine settings from the canonical per-adapter location
   * <code>vanillabp.adapters.&lt;id&gt;.*</code> (the overlay view, see
   * {@link VanillaBpOperatonProperties}). A section written as <code>{}</code> keeps the
   * keys other property sources set below it, because the platform's
   * {@link EmptySections#bindHandler()} takes part in the binding.
   */
  static OperatonEngineProperties enginePropertiesFor(
      final Environment environment,
      final String adapterId) {

    return Binder
        .get(environment)
        .bind(
            "vanillabp.adapters.%s".formatted(adapterId),
            Bindable.of(OperatonEngineProperties.class),
            EmptySections.bindHandler())
        .orElseGet(OperatonEngineProperties::new);

  }

  /**
   * Every place outside the system properties and the environment variables where the
   * emergency exit for suspended process definitions is written, for example a line of
   * application.yaml.
   *
   * @param environment The environment of the application
   * @return Where the key is written, as Spring Boot names the origin, empty if nowhere
   */
  static List<String> whereTheSwitchIsSetAsConfiguration(
      final Environment environment) {

    final var name = org.springframework.boot.context.properties.source.ConfigurationPropertyName
        .of(io.vanillabp.operaton.wiring.SuspendedProcessDefinitions.IGNORE_PROPERTY);
    final var result = new java.util.ArrayList<String>();
    for (final var source : org.springframework.boot.context.properties.source.ConfigurationPropertySources
        .get(environment)) {
      final var sourceName = source
          .getUnderlyingSource() instanceof org.springframework.core.env.PropertySource<?> propertySource
              ? propertySource.getName()
              : String.valueOf(source.getUnderlyingSource());
      if (org.springframework.core.env.StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME.equals(
          sourceName) || org.springframework.core.env.StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME
              .equals(sourceName)) {
        continue;
      }
      final var property = source.getConfigurationProperty(name);
      if (property == null) {
        continue;
      }
      result.add(property.getOrigin() != null
          ? property
              .getOrigin()
              .toString()
          : "property source '%s'".formatted(sourceName));
    }
    return result;

  }

  /**
   * The names of every property a configuration file or a property source with a list of
   * names holds. A source which cannot list its names is skipped. So is a source which a
   * webapps module of VanillaBP adds itself, see
   * {@link OperatonVersionOneKeys#isAddedByAWebappsModule}.
   */
  private static List<String> propertyNames(
      final Environment environment) {

    if (!(environment instanceof org.springframework.core.env.ConfigurableEnvironment configurable)) {
      return List.of();
    }
    return configurable
        .getPropertySources()
        .stream()
        .filter(org.springframework.core.env.EnumerablePropertySource.class::isInstance)
        .filter(source -> !OperatonVersionOneKeys.isAddedByAWebappsModule(source.getName()))
        .flatMap(source -> java.util.Arrays
            .stream(((org.springframework.core.env.EnumerablePropertySource<?>) source).getPropertyNames()))
        .toList();

  }

  /**
   * Resolves a bean the application provides. If that fails, it fails with a GUIDING
   * message, not with a bean-wiring error. The embedded engine needs a {@code DataSource}
   * and a {@code PlatformTransactionManager}. A configured adapter without a database is a
   * configuration defect. The developer has to learn about it with the remedy named, not
   * through a {@code NoSuchBeanDefinitionException}. Several datasources are refused before
   * this is asked, see {@link io.vanillabp.operaton.springboot.engine.OperatonEngineDatabase#choose}.
   *
   * @param <S> The bean type
   * @param supplierContext The bean supplier context
   * @param beanType The bean type
   * @param adapterId The adapter ID (used in the guiding message)
   * @return The bean
   */
  private static <S> S applicationBean(
      final BeanRegistry.SupplierContext supplierContext,
      final Class<S> beanType,
      final String adapterId) {

    final var bean = supplierContext
        .beanProvider(beanType)
        .getIfAvailable();
    if (bean == null) {
      throw new IllegalStateException(
          """
              Operaton adapter '%s' is configured ('vanillabp.adapters.%s.type: operaton') but the \
              embedded engine cannot be created: no DataSource/PlatformTransactionManager is available. \
              Operaton runs embedded and always needs a database - configure 'spring.datasource.*' \
              (and a transaction manager, e.g. via the JDBC or JPA starters), reference an \
              application-provided DataSource bean via 'vanillabp.adapters.%s.data-source-name' or \
              remove the adapter configuration."""
              .formatted(adapterId, adapterId, adapterId));
    }
    return bean;

  }

  /**
   * What makes an adapter id a distinct engine: the datasource its engine really runs on,
   * and its table prefix (see {@link OperatonInstanceIdentity}). It is asked of the engine
   * holders, not read from the keys. A bean <code>camundaBpmDataSource</code> takes the
   * place of the default datasource without any key, and a <code>data-source-name</code>
   * may name the default datasource by its bean name. The check of the deployment pipeline
   * would miss both, if it compared keys. See decision 60 in the Camunda 7 adapter's DECISIONS.md.
   */
  private static java.util.function.Function<String, OperatonInstanceIdentity> instanceIdentities(
      final BeanRegistry.SupplierContext supplierContext) {

    final var engineHolders = supplierContext.beanProvider(OperatonEngineHolder.class);
    return adapterId -> engineHolders
        .stream()
        .filter(holder -> holder
            .getAdapterId()
            .equals(adapterId))
        .findFirst()
        .map(OperatonEngineHolder::getInstanceIdentity)
        .orElseThrow(() -> new IllegalStateException(
            "There is no Operaton engine for the adapter id '%s'".formatted(adapterId)));

  }

  /**
   * The configured tenant of each workflow module. It is read per workflow module
   * (<code>vanillabp.workflow-modules.&lt;module&gt;.adapters.&lt;id&gt;.tenant-id</code>),
   * with a fallback to the adapter (<code>vanillabp.adapters.&lt;id&gt;.tenant-id</code>).
   * It is <code>null</code> for a module which neither names. Then the workflow module id
   * names the tenant.
   */
  private static java.util.function.Function<String, io.vanillabp.operaton.wiring.OperatonConfiguredTenant> configuredTenantsOf(
      final VanillaBpOperatonProperties overlay,
      final String adapterId) {

    return workflowModuleId -> overlay.configuredTenantFor(adapterId, workflowModuleId);

  }

  /**
   * The class loader of the application, which finds the additional keys of a fork. A registrar
   * is not told the class loader of its context, so it takes the context class loader of the
   * thread. While an application starts, that is the class loader of the application. An
   * {@code ApplicationContextRunner} with a class loader of its own sets it there as well.
   */
  private static ClassLoader applicationClassLoader() {

    final var contextClassLoader = Thread
        .currentThread()
        .getContextClassLoader();
    return contextClassLoader != null
        ? contextClassLoader
        : OperatonAdapterBeanRegistrar.class.getClassLoader();

  }

}
