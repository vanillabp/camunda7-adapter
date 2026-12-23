### The transaction boundaries are those of version 1, on every element

The maintainer decided on 2026-12-23: a process which the application claims has the transaction
boundaries of version 1 on every element, and no property switches that. The details are the
agent's: how it was measured, the places where version 2 differs, the log line, and what happens to
`camunda:exclusive`. The maintainer confirmed the four differences on the same day: three elements
and `camunda:exclusive`. The entry gets its number when it moves into `DECISIONS.md`.

#### What was wrong

Version 1 decided about `asyncBefore` and `asyncAfter` for nearly every element. Version 2.0 did so
for service, send, business rule, script, user and receive tasks only, and left all other elements
as modelled. Nobody had decided that, and no text said it. It hurts most at an event which throws a
message through an implementation. Such an event runs code of the application. In 2.0 it shares its
transaction with the elements behind it. When one of them fails, the event runs again, and the
message goes out twice.

#### What version 1 really does

Measured on 2026-12-23 with the listener of version 1.6.0 from Maven Central, on engine 7.24.0. The
model is `core/src/test/resources/transaction-boundaries/every-element.bpmn`, once with both flags
on every element and once with none. "As modelled" means that the two runs gave different results.

|                                Element                                |    Version 1     |   Version 2.0    |     From 2.1 on      |
|-----------------------------------------------------------------------|------------------|------------------|----------------------|
| service, send, script task, business rule task with an implementation | before and after | before and after | before and after     |
| the same tasks with an error boundary event                           | **after**        | before and after | **before and after** |
| business rule task which calls a decision                             | **as modelled**  | before and after | **before and after** |
| user task, receive task                                               | after            | after            | after                |
| message throw event, message end event, with an implementation        | before and after | as modelled      | before and after     |
| the same events without an implementation                             | as modelled      | as modelled      | as modelled          |
| every other throw event and end event                                 | as modelled      | as modelled      | as modelled          |
| message start event of the process                                    | **before**       | as modelled      | **none**             |
| every other start event of the process, start event of a subprocess   | none             | as modelled      | none                 |
| message start event of an event subprocess                            | before           | as modelled      | before               |
| every other start event of an event subprocess                        | none             | as modelled      | none                 |
| catch event of every kind                                             | none             | as modelled      | none                 |
| boundary event of every kind                                          | none             | as modelled      | none                 |
| exclusive, inclusive, parallel and event based gateway                | none             | as modelled      | none                 |
| plain task, manual task                                               | none             | as modelled      | none                 |
| subprocess, event subprocess, transaction, call activity              | none             | as modelled      | none                 |
| subprocess, transaction, call activity with an error boundary event   | after            | as modelled      | after                |
| body of a multi-instance activity                                     | as modelled      | as modelled      | as modelled          |
| the same body with an error boundary event                            | after            | as modelled      | after                |

The code of version 1 says something else in three places, so it was measured and not read:

- For message, signal and conditional catch events, and for message and signal boundary events, it
  sets `asyncAfter`. The callback of the event itself comes later and takes the flag away again. So
  no catch event of version 1 had one.
- For an error boundary event it means to set `asyncAfter` on the event. The engine hands it the
  activity the event is attached to. So the activity gets the flag, and loses its `asyncBefore`.
- It clears the flags of a multi-instance body. The engine reads them from the model after that.

#### Where version 2 differs, and why

**A service-like task with an error boundary event keeps `asyncBefore`.** Losing it was an
accident. Without the flag, the method of the task runs in the transaction of whatever came before
it. Behind a start event that is the command which starts the workflow. Decision 6 promises that a
handler runs in a job, and version 2.0 kept that promise here.

**A business rule task which calls a decision keeps both flags.** Version 1 had no rule for it.
Decision 5 names service-like tasks, and version 2.0 did set the flags. Taking them away would
change running applications and give nothing back.

**A message start event of the process gets no flag.** Measured on engine 7.24.0 with a start
listener which refuses the start. Without the flag, `correlateStartMessage` threw the refusal and no
instance was left. With `asyncBefore`, the call returned, the instance existed, and the refusal came
later in the job, which failed. Decision 28 lets the start listener name the workflow, build its
aggregate or refuse the start, and all of that has to happen before the caller gets an answer.
Version 1 needed the flag because it correlated inside the transaction of the caller. Version 2
starts the workflow after the commit (decision 2). A flag of the model is taken away for the same
reason, here and on every other start event.

**A modelled `camunda:exclusive="false"` stays, where the model has the flag it belongs to.**
Version 1 made every such job exclusive. Version 2.0 kept what the model says, and the wiki says so.
It decides what runs next to each other and not where a transaction ends, so it is not part of this
decision.

#### What was checked against the rest of version 2

- **Correlation and its time-to-live** (decision 53). A catch event has no `asyncAfter`, so the wait
  behind it is reached in the transaction of the correlation, as in 2.0. A modelled `asyncBefore` on
  a catch event is gone, so the engine reaches the event sooner. At an event subprocess the job is
  written in the transaction which correlates the message. A second correlation got the same answer
  with and without the flag: refused for an interrupting event subprocess, accepted for another one.
- **Concurrent tokens.** The check reads the shape of the model and no flags. The new jobs are
  exclusive, so they do not run next to another job of their workflow.
- **Call activities.** The start event of a called process has no flag, as in version 1.
- **Scaling to zero** (decision 18, and the queries in the wiki). The new jobs are due at once, as
  those of the service tasks. A command which writes one wakes the job executor.
- **Compensation** (decision 35). The flags stay on the handlers and still do nothing there.
- **A process nobody claims** (decision 43) stays as modelled.
- **An event which throws a message needs a sequence flow with an id.** The engine refuses
  `asyncAfter` without one. Every modeler writes that id, and version 1 had the same limit.

The flags are set while the engine reads a model. So they also hold for versions deployed earlier
and for workflows which already run. A job which waits at a flag that is gone now still runs, because
the job itself says where the workflow goes on.

#### What a removed flag can change for an application of 2.0

A flag right behind the start gave the start an end: the instance existed, and a failure behind the
flag was an incident in the engine. Without it, a failing gateway, catch event or call activity
belongs to the start itself. The start then fails in the outbox, and there is no instance. Four test
models of this repository relied on such flags and showed it. In version 1 the same failure hit the
job which started the workflow.

Whoever wants a boundary in such a place models an intermediate throw event without a trigger and
sets the flag there. The adapter leaves the flags of such an event alone, as version 1 did. The test
models do that now.

#### A flag of the model which does not count is named

It is one INFO line per process, and it names each flag which was taken away. A modeler sets such a
flag for a reason and would look for the missing job. It is not a warning: the model is right, and
nobody has to do anything. The line comes from the parse listener, at the moment the flags are taken
away. So it also comes for a version the engine still holds, once it is needed again. Decision 37
keeps old versions out of a message about expressions, because nobody can change them. Here it is
different: the adapter changes that version, and the line says so.

#### Tests

`Camunda7TransactionBoundariesTest` holds the last column of the table, the message which is sent
once, the refused start, the waiting workflows and the log line, all on a real engine.
`Camunda7MessageEventIT` runs the message with the job executor of an application on Spring Boot.
`Camunda7TaskProcessingIT` and, on Quarkus, `Camunda7WorkflowLifecycleTest` read the flags of a
deployed model.
