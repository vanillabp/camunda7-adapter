### Where a caller and the called process use one element id, the iteration closest to the task wins

The question and the suggested answer come from the story about the multi-instance levels. The suggested
answer was taken. The entry gets its number when it moves into `DECISIONS.md`.

#### What was wrong

A task of a called process is told the iterations of its caller (decision 22). The walk through the
executions kept the levels by the id of the element. An id is unique in one process, but not over a call
activity. So where both processes had a multi-instance element with the same id, one level was lost. It
was the wrong one. Measured on 2026-12-30 against engine 7.24.0: a task in the second of three rounds of
the called process got index 0, total 2 and the item of its caller.

#### What was decided

- **Inside, the levels are kept by process instance and element.** So the caller's levels never get mixed
  up with those of the called process. The map which the SPI wants still has the element id as its key.
- **The iteration closest to the task wins** for `@MultiInstanceElement`, `@MultiInstanceIndex` and
  `@MultiInstanceTotal` with this id, and in the map which a resolver bean gets. The one of the caller
  cannot be reached there. A task of the called process which is outside of its own iteration still gets
  the one of the caller.
- **The start warns once per pair of processes**, with the ids both of them use. `Camunda7HiddenIterations`
  finds the pairs, also where another process is in between. A modeller can act on it: one of the two
  elements gets another id.

#### Why no refusal

The model runs, and most methods want the iteration they get. A refusal would end the start of
applications which do nothing wrong. It would also be stricter than Camunda 8. The Camunda 8 adapter
refuses two CALL SITES whose elements write the same variable, because nobody can say there which of the
two ran. On one path from a caller to the called process, the inner level wins there as well. So both
adapters give the same answer, and this is no deviation.

#### Where the start says nothing

- A call activity names its process in an expression. Nobody knows at the start which process it calls.
  The rule itself holds there, too.
- A process calls itself. It has the same id twice by design, and another id would not help.
- The called process has a workflow aggregate of its own, or is in another workflow module. It never
  hears about the iteration of its caller.
- A version which only the engine still holds. Nobody can change that model any more.

#### Tests

`Camunda7MultiInstancesAcrossCallActivitiesTest#theInnerIterationWinsWhereBothProcessesUseOneId` holds the
values on a real engine, inside and outside of the inner iteration. `Camunda7HiddenIterationsTest` holds
the pairs and the message.
