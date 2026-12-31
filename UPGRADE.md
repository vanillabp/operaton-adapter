# Upgrading

VanillaBP 1 had no adapter for Operaton, so there is nothing to upgrade from in this repository.

- An application which comes from the VanillaBP 1 adapter for Camunda 7 reads the
  [`UPGRADE.md` of the Camunda 7 adapter](https://github.com/vanillabp/camunda7-adapter/blob/main/UPGRADE.md)
  first. Everything it says holds here, with `operaton` in place of `camunda7`, `Operaton` in place
  of `Camunda7` in class names, and `org.operaton.bpm` in place of `org.camunda.bpm`. These points
  differ:
  - **Web applications.** With VanillaBP 1, Cockpit, Tasklist and Admin were at `/camunda`. Here
    the module `operaton-adapter-spring-boot-webapps` serves them at `/operaton`. Their keys are
    `operaton.bpm.webapp.*` and `operaton.bpm.enabled`. The Camunda 7 guide says that
    `camunda.bpm.webapp.*` and `camunda.bpm.enabled` may stay. Here they end the start, because
    Operaton's web applications do not read them. Rename them to `operaton.bpm.*`. The
    administrator the module creates gets the group `operaton-admin`. The
    [wiki page Cockpit, Tasklist and Admin](https://github.com/vanillabp/operaton-adapter/wiki/Cockpit-Tasklist-and-Admin)
    has the details.
  - **The engine name** is `vanillabp-operaton-<adapter-id>`. Bookmarks and REST calls use this
    name.
  - **Class names in your configuration** are Operaton's, for example the SPIN plugin
    `org.operaton.spin.plugin.impl.SpinProcessEnginePlugin`. Operaton has no build of
    `camunda-xstream`, so `application/xstream` needs a plugin of your own.
  - **BPMN models stay as they are.** The namespace `camunda:` still works, see
    [Both BPMN namespaces work](./README.md#both-bpmn-namespaces-work) in the README.
- An application which comes from version 2.0 of this adapter and names Spring beans in the
  expressions of its models needs the key `vanillabp.adapters.<id>.beans-in-expressions: true` from
  2.1 on. The start ends for such a model and names the key. Read
  [the section about it](https://github.com/vanillabp/camunda7-adapter/blob/main/UPGRADE.md#from-21-on-an-expression-does-not-reach-your-spring-beans)
  in the guide of the Camunda 7 adapter, above all if workflows are running.
- An application which comes from version 2.0 of this adapter and uses compensation has a transaction
  for each compensation handler from 2.1 on. A handler which fails is repeated alone, and what the
  other handlers wrote stays. You do not have to change a model. But the order of the handlers is not
  promised, and a rolling update needs a look at the incidents afterwards. Read
  [the section about it](https://github.com/vanillabp/camunda7-adapter/blob/main/UPGRADE.md#which-elements-have-a-transaction-of-their-own)
  in the guide of the Camunda 7 adapter.
- An application which moves from Camunda 7 to Operaton reads
  [Migrating from Camunda 7](./README.md#migrating-from-camunda-7) in the README.

