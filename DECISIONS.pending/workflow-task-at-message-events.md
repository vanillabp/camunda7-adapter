### An event which throws a message is a task, as in version 1

The maintainer decided on 2026-12-23 that a `@WorkflowTask` method serves a message throw event and a
message end event, as in version 1. The details are the agent's: which events count, what the start
refuses, and what happens to a version the engine still holds. The entry gets its number when it moves
into `DECISIONS.md`.

#### What was wrong

Version 1 read the implementation of a `bpmn:messageEventDefinition` like the one of a service task.
Version 2.0 read service, send and business rule tasks only. An application of version 1 with a method
for such an event did not start any more, and the message did not point at the event. A workflow which
was already running reached the event and stopped with an incident. Nobody had decided that.

#### The rule

An event is a task where its message event definition names a `camunda:expression` or a
`camunda:delegateExpression`. Its element id is the id of the event. It needs a method, or the line
`implemented-externally=true`. Everything else is as at a service task.

An event **without an implementation** is no task. The engine passes it and throws nothing. An event
with **`camunda:class` or a connector** is no task either. No expression names a method there. Version
1 left both alone, and so does this version. A service task of that kind does need a method. This
difference is the one of version 1.

An event with **`camunda:topic`** is refused unless it is marked, as decision 42 says for a service
task. Version 1 accepted a topic on both.

#### What works at an event

Tested on engine 7.24.0, each row at both events:

|        What a method does        |                                       At the event                                        |
|----------------------------------|-------------------------------------------------------------------------------------------|
| returns                          | the workflow goes on, or ends at an end event                                             |
| throws a technical exception     | the job is repeated, and only this event with it                                          |
| throws a `TaskException`         | the subprocess around the event catches it, or an event subprocess                        |
| ... and nothing catches it       | the workflow ends, as at a service task                                                   |
| declares `@TaskId`               | the event stays open until `completeTask` or `cancelTask`                                 |
| asks for `@TaskEvent` `CANCELED` | it hears it when the open event is taken away                                             |
| reads a multi-instance round     | it gets the round of the subprocesses around the event. An event cannot be multi-instance |
| reads a `@TaskParam`             | it gets the value of the input mapping of the event                                       |

So nothing had to be refused which a service task can do. `@TaskId` needs `camunda:delegateExpression`
at both.

#### An expression without a method ends the start, also for an application of 2.0

An application of 2.0 may name a bean of its own at such an event. Version 2.0 did not read the event,
and on Spring Boot the engine called the bean. Such an application has to add one line now. The other
way was to accept the event silently. Then a forgotten method would show up as an incident of a
running workflow, which is what the wiring check is there to prevent. A WARN right before the refusal
names the event, says what changed since 2.0 and gives the line.

That line has to work for a bean. Decision 46 ends the start where a bean has the name of a task
definition, because the bean hides the method. A task which is marked `implemented-externally` has no
method. So there is nothing to hide, and the check now looks only at tasks and listeners which a
method serves. This holds for a service task as well. There the message used to ask for a new name of
the bean, although the bean was meant.

#### One method for several elements

One method often serves both events, or an event and a service task. They then have the same task
definition. The lookup by name took the first element of that name. If one element used
`camunda:delegateExpression` and the other one `camunda:expression`, the second one got the answer
meant for the first one. The engine then evaluated the expression to an object and went on. The method
did not run, and nothing said so. This was wrong for service tasks before, too. Now the element the
workflow stands at decides between tasks of the same name. A name which is evaluated anywhere else
still means the first task of that name.

A user task does not take part in the lookup by name. Its task definition is a form key, and no
expression ever means a form key. It used to take part, and it was only dropped after the lookup had
chosen it. A listener of a user task with the name of its form key was not found then, and the engine
could not resolve its expression.

#### A version the engine still holds loses only the event

The tasks of a held version are read while its workflows run. If a service task has a topic or an
expression nobody can read, the whole version is given up. Version 2 has never deployed such a
service task. But version 2.0 did deploy such events and said nothing. So for an event only the event
is left out, with a WARN. The other tasks of the version are served. This adds to decision 40, which
gives a model no task at all where the reading is refused. For service tasks that stays.

#### Tests

`Camunda7MessageEventWiringTest` holds what the start reads and says. `Camunda7MessageEventIT` holds
the table above on Spring Boot, with a tenant and with `use-prefix`, and a bean at a marked event.
`Camunda7TasksOfTheOwnVersionTest` holds the
lookup by name, and `Camunda7ListenerNamedLikeAFormKeyTest` runs the form key on an engine. `Camunda7WorkflowLifecycleTest` runs both events on Quarkus. `Camunda7UpgradeFromVersionOneIT` runs a
workflow which version 1 started through both events.
