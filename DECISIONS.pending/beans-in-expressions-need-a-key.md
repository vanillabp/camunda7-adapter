### An expression reaches a Spring bean only with a key

Decided by the maintainer on 2026-12-29, for release 2.1.

#### What was decided

On Spring Boot the engine does not resolve the beans of the application in an expression, unless
`vanillabp.adapters.<id>.beans-in-expressions` is `true`. The default is `false`. The key is a switch
for all beans. A list of beans can follow when somebody needs one. It sits at the adapter only,
because one expression manager serves the whole engine. Quarkus has no such key. Its beans were never
reachable from an expression, so there is nothing to switch.

#### Why

VanillaBP needs no bean in an expression. A task is wired by its task definition, and a condition
reads the attributes of the workflow aggregate. A model which names a bean runs on this engine only.
A default never leaves the path VanillaBP offers. Whoever leaves it says so with a key.

#### Where an application meets it

- **A model of this boot ends the start** if it names a bean. The message names each element, the
  expression, the bean with its class, and the key. JUEL itself reads the expressions, at every place
  where the engine evaluates one. A decision is read as well, where the file says that an expression
  is JUEL.
- **What something else answers is no bean.** That is the task definition of a task or listener which
  a method serves, a shared attribute of the workflow aggregate, a variable which any model of the
  workflow module writes, and the engine's own names such as `execution`. A called process often gets
  its variables from another file, and a signal carries them there as well. So the check waits until
  every file of the module was read, and one message names all findings. Where a mapping hands over
  all variables, the shared attributes of every process of the module count. Not known at the start are
  a variable which the application's code or a script sets, and one which a caller in another workflow
  module hands over. If it has the name of a bean, the start ends although the model works.
- **A version the engine already holds gets a WARN** while workflows run on it, as a standard loop
  does (decision 41). Nobody can change that model any more, and ending the start would stop every
  other workflow as well.
- **A process nobody claims gets a WARN.** It is somebody else's model, so it is not refused (decision
  43). But this adapter keeps the beans away from it, so it says so.
- **A workflow which reaches the name of a bean fails there**, with a message which names the key. A
  job of the engine ends in an incident. A message or a completed task is repeated by the outbox, and
  the workflow stays where it is. The resolver of the adapter throws. It does not leave the name
  unresolved, for two reasons. A task wired by its element id answers every name evaluated at its
  element, so an input mapping which names a bean would run the method. And the engine takes an
  unknown name in a conditional event for a condition which is not met, so the workflow would wait
  without a word. A shared attribute is the exception: a workflow of version 1 has no variable for it,
  and the migration fallback reads it.

#### What it does not cover

A script in a model still reaches the beans, because the engine hands them to the script engine on
another way. That is a setting of its own.

#### What this replaces

Decision 46 says that a bean named like a task definition ends the start. That holds only with the key
now. Without it the engine does not ask the beans, and the method runs. Decision 20 says that a
listener which names a bean is resolved by the engine and never refused. That also holds only with the
key.

#### Where it is referred to

- `Camunda7BeansInExpressions` and `Camunda7DeploymentService` in `core`
- `Camunda7TaskELResolver` in `core`
- `Camunda7SpringExpressionManager` and `Camunda7AdapterBeanRegistrar` in `spring-boot`
- the tests `Camunda7BeansInExpressionsTest`, `Camunda7BeanOutOfReachTest` and
  `Camunda7BeansInExpressionsIT`

