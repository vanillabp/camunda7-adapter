### An uncaught BPMN error ends the workflow and is reported like every other end

Decided in the story "Record that an uncaught BPMN error is reported as a normal end". The
maintainer decided that VanillaBP reports this case like any other end. The entry gets its number
when it moves into `DECISIONS.md`.

#### What happens

On Camunda 7, a BPMN error which no boundary event catches ends the workflow quietly. Measured
against engine 7.24.0: the start call returns normally, the job executor reports nothing, there is
no incident and no log line at WARN or above. The workflow ends at the task which raised the error,
and the history shows the instance as completed. The end listener of the process runs. So a
`@WorkflowEnded` method gets `COMPLETED`, with the id of the task which raised the error as the
element where the workflow ended. Camunda 8 raises an incident at the same place.

#### The decision

An uncaught BPMN error ends the workflow, and the adapter reports it like every other end: as
`COMPLETED`, with the id of the activity where the workflow ended. Nothing in the adapter treats
this case in a special way. It does not log it, it does not raise an incident of its own, and it
does not report another kind of end.

#### Why

BPMN leaves the uncaught error to the engine. VanillaBP passes the error on to the engine and does
not follow it. To report it differently, the adapter would have to know that an end came from an
error, and the engine does not say so. It would also report a fact which the engine itself does not
see as a problem. A modeller who wants the error handled draws a boundary event for it.

The wiki page "Deviations" describes the difference to Camunda 8. The class javadoc of
`Camunda7WorkflowEndedListener` says the same. `Camunda7WorkflowEndKindIT` holds the behaviour
against the embedded engine.
