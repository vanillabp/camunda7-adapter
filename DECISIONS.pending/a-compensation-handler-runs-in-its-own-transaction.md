### A compensation handler runs in its own transaction

The maintainer decided that VanillaBP has to solve this and not only describe it, because the same
business code must behave the same on different BPMS. How it is done is the agent's work, and so are the
measurements. The entry gets its number when it moves into `DECISIONS.md`.

#### What was decided

Each compensation handler which is a service-like task has a job, and so a transaction of its own. A
handler which fails is repeated alone. The model stays as it is, and there is no key for it.

#### How it works

The engine starts a compensation handler with an operation which never reads `asyncBefore`. So the flag
of decision 5 does nothing there. The engine takes other event handlers and other job handlers from its
configuration, though (`customEventHandlers`, `customJobHandlers`). `Camunda7CompensationHandlerJobs`
replaces one of each:

- The event handler for compensation writes the job which the flag asks for. It is the engine's own
  job for `asyncBefore`, at the element of the handler.
- The job handler for asynchronous continuations starts the compensation handler. It does it the way
  the engine starts one without a job.

The second part is needed for a handler with an input or output mapping. The engine makes a scope of
such a handler. Its own job handler would create that scope a second time, and the handler then fails
when it ends (`"activity" is null`).

#### What was measured

On 2026-12-30, against engine 7.24.0 on H2:

- **Transactions.** Every handler had one of its own: with the throw event in the process, in a
  subprocess, as an end event, for a subprocess which had ended, and for a canceled BPMN transaction.
  With and without an input mapping.
- **A failure.** The failed handler used its own three retries, and its incident was at the handler.
  The other handler ran once. Before, the retries and the incident were at the element in front of the
  throw event, and all handlers ran again.
- **What the cockpit of the engine shows.** The history has the same elements in the same places. While
  a handler waits for its job, it is shown below the throw event.
- **A deleted workflow.** It can be deleted while handlers wait. This needs care: with the state in
  which the engine creates the execution of a handler, deleting it failed for a handler with an input
  mapping. So a waiting handler gets the state of any other element which waits for its job.
- **A BPMN error of a handler.** An event around the compensation catches it. The handlers which still
  wait are canceled. Without the jobs the engine fails here with an `IndexOutOfBoundsException` when
  another handler has not run yet.
- **A workflow which already runs.** The two parts belong to the engine and not to a deployment. So a
  workflow of an older version, of version 1 as well, gets the jobs for its next compensation.

#### The order of the handlers

BPMN asks for the reverse order. The engine sorts the handlers like that, and the jobs are written in
this order. The job executor usually runs them in this order as well: 60 of 60 workflows did. But it
does not promise it. The query for the next jobs has no order, and a handler which waits for its next
retry lets the others pass. Decision 29 already says that VanillaBP promises nothing about this order.

The jobs exclude each other like all jobs of one workflow. So two handlers still never run at the same
time, and decision 29 keeps its result. A handler with `camunda:exclusive="false"` is the exception, as
everywhere else.

To promise the order, the second job would have to be written when the first handler ends. In between
the engine would hold a handler without a job. A step back to an older version of the adapter would
then leave the workflow waiting forever, and nothing would report it. That price is too high for an
order nobody promises.

#### What it does not cover

- **The last handler.** What follows the throw event runs in the transaction of the last handler, up to
  the next element with a boundary. If it fails, the last handler runs again. Before, all handlers ran
  again. A model which sets `asyncAfter` on the throw event gets a boundary there. The adapter leaves
  the flags of that event alone.
- **A step back.** While a handler waits for its job, an older version of the adapter can take over, in
  a rolling update or after going back. It runs the job of a plain handler. The job of a handler with
  an input or output mapping fails there, if the compensated task is not in a subprocess. It uses up
  its retries and works again once the new version runs and somebody raises them.
- **A handler which is a multi-instance activity** runs once and not once per item, sequential or
  parallel, with and without the jobs. That is the engine: it starts the element inside of the loop and
  never the loop, and nothing is left behind.
- **A process nobody claims** stays as modelled (decision 43), also where its model has the flag.
- **A handler which is a user task, a receive task, a call activity or a subprocess** starts as before.
  The service tasks inside a subprocess or a called process have a job each anyway.

#### What this replaces

Decision 35 says that a compensation runs in one transaction and that the deployment warns about it.
Both are over, and the warning is gone. In decision 5 the half sentence about a compensation handler no
longer holds. In decision 29 the last two points of the measurement describe the engine without the
adapter. In the decision about the transaction boundaries of version 1, the line about compensation
says that the flags do nothing there, and now they do.

The list of watched settings in decision 61 grows by `customEventHandlers` and `customJobHandlers`. A
plugin may add entries to both, but it may not remove the adapter's. If a plugin adds a handler for the
same type behind the adapter's (`compensate` or `async-continuation`), the engine uses that one without
a word, and the guard does not see it, because the adapter's entry is still in the list.

#### Camunda 8

There a compensation handler is a job like every other service task. So the same model now has the same
transactions on both engines. Camunda 8 hands out all handlers of a throw event at once, here they run
one after the other.

#### Tests

`Camunda7CompensationHandlerJobsTest` holds everything above on a real engine.
`Camunda7CompensationTokensTest` holds what the engine does without the two parts.
`Camunda7CompensationIT` runs a compensation in an application on Spring Boot, and
`Camunda7WorkflowLifecycleTest` on Quarkus.
