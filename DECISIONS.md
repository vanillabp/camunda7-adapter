# Decision log

The code of this repository points at the decisions below. A number is handed out once. It is never
reused or renumbered, so a citation always finds its entry. A decision which gets overturned keeps
its entry. The entry is marked as superseded and names the entry which replaced it.

A citation in code reads `see decision 3 in the repository's DECISIONS.md`. It names an entry of
THIS repository only. A decision which the platform shares has its own entry in
`adapter-platform-integration`, written from that side. A pointer into another repository breaks
easily, and this log exists to avoid that kind.

The links below point into this repository's [`README.md`](./README.md). The README has the details
an entry leaves out on purpose.

### 1. The workflow aggregate is shared as process variables

Camunda 7 runs embedded, so the EL resolver (the part of the engine which evaluates expressions)
could read the aggregate live. But exactly that makes a model portable in one direction only:
`${riskAcceptable}` would work here and fail on every remote BPMS. So the adapter writes the values
an aggregate shares as process variables, at every point where it talks to the engine. The engine
evaluates its expressions against those variables.

Reading an attribute through the EL resolver stays as a migration fallback for workflows started
before. It answers only where the engine has no variable with the name an expression asks for. The
fallback will be removed, but no version is named for that, because nobody can promise a date
today. Whoever needs a date asks the VanillaBP team. So no message, README or wiki names a version.

Instead of a version, a reader can watch the fallback itself. It warns once per workflow module,
process and name that it answered an expression by reading the aggregate. It also says, at most once
an hour, how many workflow instances it has served since the application started. That count falls
on its own, because a workflow stops needing the fallback as soon as it reaches a point where this
adapter writes the shared values. A count which keeps growing says something else: a model reads an
attribute which is not shared. The startup check names those expressions.

`Camunda7UnsharedExpressionCheckIT` asserts the sentence the startup check prints about the
fallback. So a message which names a version again fails the build.
See [Sharing the workflow aggregate](./README.md#sharing-the-workflow-aggregate).

### 2. A workflow is progressed after the caller's commit

Every operation which moves a process forward is scheduled through the phase-two outbox, the same
way a remote BPMS works. Sharing the caller's transaction was possible, but it is not enough. An
engine command which loses a concurrency conflict cannot be repeated inside that transaction,
because the conflict marks the transaction rollback-only. And repeating just the engine part would
move the process forward while the application rolls back.

Phase one still asks. An embedded engine answers for free and in the same transaction, so a task
which is gone or a workflow which is unknown is reported where the application called. What phase
two does is idempotent (doing it twice has the same effect as doing it once), because the outbox
delivers at least once. A test which called VanillaBP has to wait for the engine to catch up. It
cannot read the engine's state in the next line.

### 3. Workflow modules are kept apart by scoping the identifiers

Camunda 7 has tenants, but a workflow module may also put a prefix on its identifiers instead. Then
there is no tenant to ask. So the adapter always talks to the engine with the SCOPED identifiers:
process ids, decision ids, message and signal names, error and escalation codes. The core's
registries stay keyed by the plain ones, and the adapter translates a delivery from the engine
before the core sees it. A task definition is not on that list. Camunda 7 keeps it inside the
process, so it stays as the model wrote it (decision 17). The mode is configured per workflow
module, so no code may assume either shape.
See [Keeping workflow modules apart](./README.md#keeping-workflow-modules-apart).

### 4. A class opens its fields one by one, not as a whole

The process service, the deployment service and the engine holders of this adapter have dozens of
fields. Most of them are collaborators which nobody outside the class needs. Which of them a caller
may read is part of the surface of the class. So each field gets its own accessor, and `@Getter` on
the class is refused even where an IDE offers it. It would publish the current field list, and then
also every field a later change adds.
`@SuppressWarnings("LombokGetterMayBeUsed")` on such a class keeps that offer from coming back.

### 5. The adapter changes the BPMN it deploys, and only in ways the model's author can predict

An embedded engine offers no other place to hook in. A remote BPMS gets some things for free from
its own protocol. This adapter has to put them into the model before it is deployed. `prepareBpmn`
and `wireBpmn` write two things into the deployed BPMN. The first is the business key handed into a
call activity which runs on the SAME workflow aggregate, together with the note which says so
(decision 22). The second is the scoped identifiers of decision 3. The parse listener adds the rest
while the engine parses the model, so the deployed XML does not show it:

- the `asyncBefore`/`asyncAfter` flags which make a service-like task a transaction boundary,
  for a compensation handler as well (decision 77),
- built-in task listeners for the user-task events,
- execution listeners for the start and for the end of a workflow.

Each of these follows a rule which keeps the deployed model predictable. The end listener is added
only where a `@WorkflowEnded` method exists. The start listener goes onto every start event the
process itself holds and onto no other (decisions 27 and 28). The business key is not injected where
the called process has an aggregate of its own, or where the application modelled a
`camunda:in businessKey` itself. The scoping rewrite runs once per FILE and not once per process,
because all processes of one file share a model.

All of this happens only to a process which a `@WorkflowService` class of this application claims
(decision 43). The parse listener and `wireBpmn` leave a process nobody claims, and a process
somebody else deployed, exactly as modelled, flags included. The wiki lists what the adapter adds in
[What the adapter changes in the BPMN it deploys](https://github.com/vanillabp/camunda7-adapter/wiki/Home#what-the-adapter-changes-in-the-bpmn-it-deploys).

### 6. A task handler runs inside the engine's own job transaction

Camunda 7 delivers a task inside the transaction of the job it is executing. So this adapter runs
the handler in that transaction and does not open one of its own. This is what makes the three
outcomes exact:

- a `TaskException` throws a `BpmnError`, and the aggregate is COMMITTED,
- a handler which keeps the task open leaves the activity open,
- any other exception rolls the job transaction back. The engine then lowers the job's retries and
  delivers again.

So here the engine's retry IS the recovery. On the application's datasource nothing is
deduplicated: a job the engine hands out again proves that nothing was committed. An application
which gives the engine a datasource of its own loses that proof.

On such a datasource the answer is different. An engine on a datasource of its own runs its job
transaction on a resource which the application's persistence cannot join. So VanillaBP opens the
transaction for the handler and the workflow aggregate. That transaction commits before the job
does, and a job the engine hands out after that is a repeated delivery of committed work. Such an
adapter id answers `deliversTasksAtLeastOnce()` with `true`. It names each delivery by the id of the
job at hand, and the engine keeps that id across its retries.

A delivery is recorded in both datasource modes, and only the deduplication differs. Story 879 of
the platform gave a delivery which names no id a record of its own. Such a record takes no part in
the deduplication. It still answers the two other questions a record answers: which BPMS holds the
task, and which kind of id the id of that task is. So a caller who completes a task which is gone is
told which method to use, instead of getting a list of guesses. So this adapter writes a record on
the application's datasource as well as on an engine datasource of its own. It also writes one for a
user-task notification, in both modes.

A user-task notification is not deduplicated in either mode, because no delivery of a user task is
named. One transaction creates every user task the token reaches, so the job id would name several
notifications. And the id which is unique per task is generated while the task is created, so it
does not survive the rollback which causes the repetition.

`Camunda7UserTaskDeliveryRecordIT` holds what a user-task notification leaves behind.
`Camunda7RepeatedDeliveryIT` holds the two datasource modes side by side.

### 7. `table-prefix` says the tables are already there

Camunda's own schema management ignores the prefix and creates `ACT_*` tables without it. That is
not a guess. The engine says so itself in `ProcessEngineConfigurationImpl#setDatabaseTablePrefix`,
and its shipped DDL names every table literally. So `table-prefix` in this adapter means that
somebody else created the prefixed tables. Two failures with a guiding message keep the
misunderstanding out: a prefix together with a `database-schema-update` which creates the schema,
and a prefix without the tables. Both are checked before the engine is built. This also keeps
stray tables without the prefix out of a shared database.

We tried to rewrite the shipped DDL in the adapter and rejected it. Every substitution which looks
right either hits the `ACT_ID_` and `ACT_INST_ID_` COLUMNS or leaves an index name behind. Neither
shows up before something runs. See
[Two engines on one database](./README.md#two-engines-on-one-database-table-prefix).

### 8. A probe and a write answer for the scope of the call, never for a business key alone

Aggregate ids are unique per aggregate type, not across an application. So two workflow modules
whose aggregates count from one both have an id `1`. So every probe filters on the server side by
the scoped process definitions of the calling `WorkflowScope` and by the tenant. It does so for
running and for historic instances. The same filter narrows the instance lookup behind
`aggregateChanged`.

The write matters more than the answer. Setting a variable in Camunda 7 makes conditional events
evaluate again. And the technical marker is written even where the aggregate shares nothing. So an
unfiltered lookup would not just report a foreign workflow wrongly, it would move it forward. Two
instances inside the adapter's own scope break an assumption. They end with a message which names
the aggregate, the scope and both instance ids. The branch which got a task id has no filter,
because an execution id names exactly one execution.

### 9. A nested shared value travels in the engine's own serialization format

Our first choice was to write shared values as a JSON string. We dropped it: an expression with dots
has to walk into the value, and it can only do that when the engine holds the value as an object
variable. So `serialization-format` is resolved per workflow, workflow module and adapter. The
adapter also honours the engine's `defaultSerializationFormat`.

That needs a data format in an embedded engine. A data format needs a process engine plugin, and
this adapter refused plugins before. Now it applies every `ProcessEnginePlugin` bean of the
application. `engine-plugins` configures a plugin by class name. Its properties go to Camunda's own
`PropertyHelper`, so the values convert exactly as they would in a `bpm-platform.xml`. Without a
format the adapter warns once that Java serialization applies.

**Addendum:** decision 68 adds that there is no task level for `serialization-format`. A value set
there ends the start.

### 10. A start asks the engine for numbers, and asks as many of them on the last day as on the first

While an application boots, this adapter answers questions from tables which grow for as long as
the application is in production. How many workflows still run on an old version of a process? How
many of them will the configured scope never reach? Which versions does the engine hold, and what do
their models look like? A start of ten seconds must not become a start of two minutes because the
application did its job for two years. The platform states this rule for every adapter as decision
19 of its own DECISIONS.md.

For Camunda 7 that means two things. First, a question about a quantity is a `count()`, and the
engine answers it from an index. Fetching the executions and counting the list gives the same
answer, but at a price which rises every year. Second, the adapter asks a definition query once for
the whole process. `fetchDeployedVersions` reads every version anyway, so it keeps the definition
ids it saw. The questions which follow are answered from those ids and do not ask again.

What does grow is the number of versions the engine holds: one per deployment which changed a
model. The questions about older versions grow with it. We accept that on purpose. Those questions
are what the check is for, and with `outfaded-versions` an operator says which versions are no
longer interesting. `Camunda7StartupQuestionCostTest` counts what a start asks.

### 11. What this adapter does per operation is a handler, not a pair of methods

VanillaBP's adapter SPI (the interface an adapter implements) used to ask for two methods per
outbound operation. This adapter had eighteen of them: nine phase-one checks and nine phase-two
actions. Most of them were a single line which called a private helper. A new operation meant two
more methods in every adapter, next to the four places the core needed for the same operation.

The SPI now asks for a map instead: one `PhaseOperationHandler` per `PhaseOperation`. Each handler
is the pair of "ask" and "act" for this engine. Everything else about an operation belongs to the
operation. This adapter provides that map, and the eighteen methods are gone. What the handlers do
has not changed. They call the same helpers the methods called, so nothing about the engine, the
checks or the idempotency moved with them.

Two things matter for whoever adds the next operation here. First, the map says what this adapter
serves. An operation missing from it is one this engine has nothing like, and VanillaBP refuses to
boot if one is missing which every adapter has to serve. Second, the phase-one half is where this
adapter is most useful, because an embedded engine answers from the caller's own transaction. The
platform's decision 29 says why the operation itself carries no engine knowledge at all.

### 12. A suspended process definition counts, and the only way past it is a system property or its environment variable

Deleting a process definition really removes it here. The engine drops it from the database and the
definition query no longer returns it, so the startup check for old process versions stops reporting
about it by itself. Camunda 7 also offers suspending, and that is not the same. A suspended
definition comes back the moment somebody resumes it. Its workflows never went away, and a
`@WorkflowTask` method missing for one of their tasks is still missing afterwards. If the check went
quiet because somebody suspended a definition, it would drop the finding while nothing is settled.
The finding would come back as an incident on a live workflow, and the check exists to prevent
exactly that. So the definition query names no suspension state, and a suspended version is checked
like every other one.

There is one situation this rule cannot cover: an application has to run now, and nobody can clean
up an old version at this minute. For this case there is `vanillabp.ignore-suspended-process-definitions`,
and next to it the environment variable `VANILLABP_IGNORE_SUSPENDED_PROCESS_DEFINITIONS`. Where
both are set, the property wins. Only the value `true` counts, in any case. Any other value is
reported and changes nothing.

It is a system property and not a configuration key. This is the part most likely to be "fixed"
later by somebody who does not know why. A configuration key lands in an `application.yaml` and gets
committed. Then it stays set forever, and nobody notices it again. This switch is meant to be a
decision for exactly this start, typed where people can see it. That is also why every start says
out loud that the switch was used and which versions it hid. And it is why nothing about this is
remembered.

The environment variable is an equal way in, not just a convenience. A Quarkus native image reads
neither `JAVA_OPTS` nor `JAVA_TOOL_OPTIONS`, and a container usually carries its `-D` arguments
there. Without the variable, the switch would do nothing at all in a native image and also say
nothing about it. An emergency exit which quietly fails is worse than none.

The name has no adapter part and no adapter id. It holds for every VanillaBP adapter whose BPMS can
suspend a definition (today only this one), and somebody who looks for a way out in an emergency
should find one switch, not three. An application which runs two Camunda 7 adapter ids cannot use
the exit for only one of them. That is the price, and we pay it on purpose.
`SuspendedProcessDefinitions` is the single place where all of this lives.

**Addendum:** decision 69 adds how the platforms see the key. On Spring Boot the overlay binds it,
and the key written as configuration ends the start.

### 13. The workflows of a renamed process are served from the models the engine still holds

A workflow module may declare a BPMN process id under which it deploys nothing. This is how a
renamed process keeps being served. Camunda 7 evaluates the expressions of the model a workflow was
STARTED with. So those workflows need the connectables of a model which this application no longer
has: the expression text of every task, the element it is evaluated at, and the way the task is
wired. The engine has that model in its own repository. So the adapter reads it from there, version
by version, through the same extraction a deployed model goes through.

The alternative was to build the connectables from what the application says it serves. The core
names that (`taskWiringOfProcessesNobodyDeployed`), and it is enough on a BPMS where a subscription
is a name. Here it is not enough, because a connectable is more than a name. A `camunda:expression`
task completes when its handler returns. A `camunda:delegateExpression` task can stay open for a
`@TaskId` method. This difference decides what the EL resolver hands back to the engine, and no list
of task definitions says which of the two a task is. A guess would either close a task which has to
stay open, or keep one open which nobody will complete.

Reading the models has two effects. First, every version the engine holds is wired, because a
workflow may sit on any of them. A task which several versions share is registered once. Second,
the wiring validation does NOT run over these versions. An earlier generation of this application
deployed them. A task the application dropped since then is what the check for old process versions
reports, together with the count of the workflows affected. Ending a boot over a model nobody can
change any more would be the wrong tool for that finding.

If the extraction refuses a model, the adapter skips it with a warning and does not end the boot.
The same extraction refuses an external task and an expression VanillaBP does not understand. A
model which THIS BOOT brings should be refused that way, because it can still be fixed. A model
deployed years ago cannot. So the versions which can be wired are wired. The one which cannot is
named, together with what a workflow on it runs into.

This needs the definition query which the version check runs anyway. `fetchDeployedVersions` reads
every version of the process and now keeps the definition ids by version. So reading the models
costs no query of its own, as decision 10 asks.
`Camunda7DeclaredProcessWiringTest` holds the task kinds and the skipped version.
`Camunda7RenamedProcessIT` holds the whole thing against a running engine.

### 14. An extension reaches the engine through a customizer, not through the engine

The Business Cockpit of version 1 got its engine hooks from Camunda's Spring Boot starter. An
engine plugin carried its parse listener, and the starter's history eventing told it that a
workflow had started or ended. This adapter builds the plain engine itself, because both starters
are locked to platform releases which have reached their end of life. So neither hook exists any
more, and an extension had no place at all to put a listener.

`Camunda7EngineCustomizer` is that place. It is SPI for Camunda 7 only, and it lives in this
repository, not in the VanillaBP core. Engine hooks belong to the engine's adapter. A core which
knew about BPMN parse listeners would know about Camunda 7.

A customizer can contribute three things, and the shape of each one matters. Parse listeners go
BEFORE or AFTER VanillaBP's own. That decides the order of the listeners they attach to an element.
A built-in task listener contributed "after" runs after the one the adapter attached. An extension
which tracks user tasks needs this order. The order comes from Camunda's own pre/post parse-listener
lists, not from anything this adapter arranges
(`Camunda7EngineCustomizerIT#theParseListenerSeesTheUserTasksAfterVanillaBp` pins it). A history
event handler is installed as a COMPOSITE next to the engine's own. So the history level and
everything else about history stays as configured, and history is still written. And `customize`
hands over the configuration itself, for what the other two do not cover.

A customizer is asked once per configured adapter id, with that id. Two ids are two engines. An
extension which registers something per engine has to be able to tell them apart. For the same
reason every other per-adapter object of this adapter exists once per id.

### 15. A check reads the engine's models without asking who deployed them

The platform's decision 38 has the rule. A check against a BPMN model must not depend on which
application version deployed the model it judges. And a check which cannot see every model that
could hold the answer stays silent and does not refuse. In this adapter the rule shows up in three
places.

The engine STARTS workflows of an id which is only declared on its own. The timer of the old model's
latest version keeps firing after the rename, and its signal subscription keeps matching. So every
listener which serves such a start has to find its way back from the engine's definition key to the
workflow module and the plain id. This registration happens the moment the core asks for the id's
version catalog (`processVersionCatalogOf`), not later. The reason: the first read of that catalog
makes the engine parse the old definitions. The parse listener uses exactly this registration to
decide whether to attach an end listener. And a parsed definition stays cached, so registering
after the parse loses the end notification for good. The plain signal names of the signal start
events of a held model are read from the engine's own copy while its versions are wired. Nobody
registered them at deployment, because nothing was deployed.

The refusals of the extraction judge a model which is being DEPLOYED. A model the engine already
holds is only being read. Two paths read it: the wiring of a declared id (decision 13 skips such a
version with one warning) and the startup check about older versions. That check used to END THE
BOOT over an external task (`camunda:topic`) in a version deployed years ago. Both read paths warn
now. They name the version as a version, and no longer put it into a message slot which said "file".
The check answers for the rest of the model.

`Camunda7DeclaredIdRuntimeIT` measures the starts and the end against a running engine under
`use-prefix`. `Camunda7HeldModelReadingTest` measures the reading, which never refuses.

### 16. A number the engine has no variable type for keeps its class

Camunda 7 stores a short, an integer, a long, a double, a boolean, a string, a date and bytes as
themselves. A `BigDecimal`, a `BigInteger` and a `Float` fit none of those. This adapter used to
widen them to a double on the way in. So the value a model read was not the value the application
held: `120.50` shows as `120.5`, a `BigInteger` above 2^53 loses its last digits, and a `Float` of
`0.1` shows as `0.10000000149011612`. Version 1 read the live workflow aggregate and had none of
these problems.

The conversion did not help either. As soon as one operand of a relational operator is a
`BigDecimal`, EL converts both operands to `BigDecimal`. So `${total > 100}` compares numbers
against the object itself. Equality is the one case where this does not help: `${total == 120.50}`
converts the same way and then calls `equals`. So it is false against the live object, and it was
true against the widened double. Version 1 also answered false, because it held the live object
too. A model which compares a decimal for equality was already wrong before the upgrade.

So those three types travel as object variables, like every other value the engine has no type
for, and in the format decision 9 names. The `Character` conversion stays. EL compares a character
to `'A'` and to `"A"` the same way, so writing it as a string loses nothing and gives a readable
variable.

The price is that the format then decides what the value reads as. This adapter reports that and
does not work around it. A startup check writes a sample of the type through the engine's own
serializer for the configured format. Where what comes back is not what went in, it warns, per
attribute the models read. It measures and does not judge from a list of types, because the data
format belongs to the application. A warning about something which works is worse than a missing
one. Where the adapter's own configuration names no format, the check says nothing at all. It also
says nothing where it cannot measure: when there is no sample of the type, no serializer for the
format, or an engine which will loudly refuse the first push by itself.

`Camunda7VariablesTest` holds the rule. `AbstractNestedExpressionsIT` with its two subclasses holds
what each format answers at runtime. `Camunda7SerializationRoundTripTest` and
`Camunda7LossyFormatCheckIT` hold the check.

### 17. The engine answers for a process id and a decision id, and the deployment stamp is only a hint

The platform's decision 38 has the rule. A check which cannot see everything that could hold its
answer stays silent. And where the BPMS can be asked, a finding about a model somebody else
deployed is a warning, never the end of a boot. The platform's decision 40 splits the work for a
name clash: the adapter asks, and the core words the message. This entry says what this engine can
be asked for Camunda 7, and how far its answer goes.

Two kinds of identifier are keys of the repository, so the adapter can query both. It asks about
every BPMN process of a workflow module in one statement (`processDefinitionKeyIn`). It asks about
decisions one by one, because the decision query has no batch filter. Neither query names a
version. Our own deployment creates the newest version of a key which another deployment may have
held for years, so asking for the latest version would find only ourselves. Neither query names a
suspension state either, for the reason decision 12 gives. The tenant belongs in both filters,
because a second tenant on one engine is a valid setup and not a clash.

A message name, a signal name, an error code and an escalation code are in no index. They live in
the models. Reading one model per version the engine holds is the growth which decision 10 forbids
for a start. Where the models are read anyway, the question costs nothing, and that is where the
adapter asks it: from what it read out of the models of this deployment, and from the model of a
held version which the check of older versions already reads. A task definition is not a question
here at all, because Camunda 7 keeps it local to the process. VanillaBP's EL resolver evaluates the
expression inside the process, and nothing subscribes to it across the engine. This is also why
this adapter does not rewrite a task definition.

The hard part is not the query. It is to tell a foreign holder apart from this application's own
history. The adapter can ask about the Camunda deployment, and the part of its stamp which helps is
the NAME. Every VanillaBP generation deploys a workflow module under the module's own id, version 1
included. Version 1 wrote the application name into the source, where this adapter writes the
adapter id and the workflow module id, as `<adapter id>:<workflow module id>`. So one query finds
the deployments named after the module being deployed, and a definition which belongs to one of
them says nothing. Reading the source instead
would report every definition of an application which upgrades from version 1, on its first start
and on every start after it.

A definition under another deployment name is reported, and the source then says how sure the
adapter can be. If the source ends with `:` and the deployment's name, a VanillaBP adapter wrote
it, and the report is not certain. Another adapter id is what a migration between two engines
looks like, and another workflow module of this application also writes its own name. Any other
source was written by something else, like
a modelling tool or an application which deploys its models itself. That one is reported as
certainly foreign.

This cannot see a second application which deploys a workflow module with the same id. It writes
the same deployment name, and no column of the engine's deployment table names an application.
Reading that name as ours keeps the check from warning about this application's own history on
every boot. That is the price, and we pay it on purpose. Nothing of all this is cached, and no
runtime path reads it.

`Camunda7IdentifiersTheEngineHoldsTest` holds the queries and the stamp against a real engine.
`Camunda7DeclaredIdentifiersTest` holds what a model declares and what a held version still
declares. `Camunda7StartupQuestionCostTest` holds that a boot asks once per workflow module plus
once per decision.

*Changed on 2026-11-10 by story 2112, decided by the maintainer: the source used to be
`camunda7:<adapter id>`, and a source which named a Camunda 7 adapter of VanillaBP made a report
uncertain. The two sentences about the source describe the new format. Nothing else changed.*

### 18. An idle engine is told when to wake up instead of asking whether it is time yet

The Camunda 7 job executor does not wait, it polls. It polls every 5 seconds, and up to every 60
seconds while nothing happens. Every one of these cycles is a database command. An application
which spends most of its life waiting for a timer pays for that on a database billed by active use.
A longer interval does not solve this, because it makes a timer late and the polling still does
not stop. The solution is a question with an exact answer: when is the next job due?

So a cycle which found nothing asks the engine for the one job with the earliest due date after the
moment that cycle began. Then it waits until that time. "Found nothing" has to mean all four of the
following at once, or the wait would be about load and not about a due date:

- every engine handed out fewer jobs than were asked for,
- nothing was lost to another node's lock,
- the acquisition did not fail,
- the threads which execute jobs were not full.

In every other case the engine's own backoff stays as it is.

Two details of that question are decisions, not taste. First, it asks for ONE row. The answer it
needs is a moment, and the database would read every further row and nobody would look at it.
Version 1 listed every future job and used the first. Second, it uses the clock of the cycle which
just ran, not a fresh one. Reading the clock again opens a gap of a few milliseconds. A job which
falls due in that gap shows up in neither answer and nothing ever wakes for it. The acquisition loop
subtracts the same moment from the wait it gets back, so a job which came due in the meantime starts
the next cycle at once. Version 1 also let the normal backoff reach its 60 second ceiling before the
due-date logic started at all. That spent about two minutes of polling on every quiet period to save
one query per cycle. The query is one indexed row, and it replaces the cycle it would otherwise
have cost. So these stages are gone.

There is no upper limit on how long this may wait. The due-date query answers the question exactly,
and a job which this node writes itself wakes it. The platform's outbox answers the same question
with a limit, because there it cannot see a second node's write at all. Here the limit would only
hide the case named below. And a reader who thinks the limit is about timing sets it to seconds and
gives the whole saving back.

The waking hangs off the TRANSACTION, not off a list of methods. Every engine command asks its own
commit to wake the acquisition, and only an engine command can write a job. So all of these are
covered, and the code names none of them: a workflow which is started, a message which is
correlated, a task which is completed, a signal, a continuation the engine wrote for itself, a retry
it rescheduled, and a request to Cockpit or to the REST API. Version 1 published an event from four
places in one class. So a plain save of a workflow aggregate, a signal and a continuation inside the
engine woke nothing.

That hook is the engine's command chain, not a post-commit hook per platform, because neither
platform has one. Somebody has to call the post-commit mechanisms of Spring and Quarkus from inside
the transaction. The only place where this adapter is inside every transaction which could have
written a job is the engine's own command. Underneath, the engine's transaction context uses exactly
those two mechanisms. On Spring Boot it is a synchronization registered with
`TransactionSynchronizationManager` which acts on `afterCommit`. On Quarkus it is a JTA
synchronization which acts on a completion which committed. The adapter adds the one place which
registers it.

It helps to say what the engine already does by itself. This is what makes the due-date wait the
feature and the waking a detail. `JobManager` hints its own executor after a commit which inserted a
job due now. For a timer it hints only where the due date falls inside the executor's wait time. A
job due LATER is the gap. Without the due-date wait, covering that gap shortens nothing at all.

This does not cover a second application which writes jobs into the same engine. That
application's commit runs in its own process and reaches no listener here. So a node which waits on
a due date computed before that write learns about the job only when its own question runs next.
This adapter does not support two applications against one engine, and this is one of the reasons.

Where the feature is on, the engine's metrics reporter is switched off. The reporter has a timer of
its own and writes its counters through a database command every 900 seconds. That would wake an
engine four times an hour which was meant to stay quiet. A feature which waits for an hour and is
then woken by its own metrics has saved nothing. Only the writing stops. The counters are still
kept in memory. An application which needs the written metrics says so with `db-metrics-reporting`,
and the startup message tells it what that costs.

Where the feature is on, jobs are acquired by due date. Waking for the earliest due job and then
acquiring in some other order picks the wrong job as soon as more jobs are due than one cycle takes.
That order needs a database index. The index is the operator's work, and the startup message asks
for it by name. `jobExecutorPreferTimerJobs` stays as the engine has it. A preference between kinds
of job is a different question. Version 1's README claimed both flags, while its code set neither.

`Camunda7DueDateSleepTest` holds the waiting rule against a real engine. This includes the count of
connections an idle engine takes, a job due later, a commit which shortens a running wait, and an
engine which holds no job at all. `Camunda7JobExecutorSleepTest` holds what the two keys decide and
what the startup message says. `Camunda7StartupQuestionCostTest` holds that the question asks for
one row. `Camunda7SleepingEngineIT` and its Quarkus twin hold that a booted application on either
platform takes no connection while nothing is due.

**Addendum:** see decision 71. `acquire-by-priority` and `prefer-timer-jobs` have keys now, and
both work together with the sleep.

### 19. The tenant answers for two workflow modules, and it is resolvable per module

The core asks this adapter whether its own isolation keeps two workflow modules apart, because the
core cannot see the scopes of a BPMS. The platform's own decision log says why the answer ends a
boot instead of warning. This entry says what Camunda 7 answers. On this engine it is one question:
would the two modules be deployed into two different tenants? So the adapter resolves the tenant of
each module through the same method the deployment uses to resolve its tenant, and compares the two
names. Reading a property instead would answer about the configuration and not about the engine.
Those are not the same thing. The mode may drop the name, and the name may come from a level the
reader did not look at.

Having no tenant counts as a scope here. A workflow module under `use-prefix` or `none` reaches the
engine without a tenant. So two such modules share every process definition key they both declare,
while one of them and a module with a tenant share none. Answering "separated" for a module without
a tenant would hide a clash which the prefix no longer covers. A mixed configuration produces
exactly this.

With this entry, the tenant name became resolvable per workflow module, not only per adapter. There
are three reasons, and the first one decides it. The refusal the core writes tells the developer to
give one of the two modules a scope of its own, and the key it names is the module's key. A fix the
message recommends has to work. Second, the adapter would otherwise answer a question it cannot
answer right. An application could only say one name for every module, and the answer would always
be "separated by nothing". Third, the name belongs to the level the deployment belongs to.
VanillaBP resolves an adapter's properties over the levels anyway, and a tenant which every module
shares is the special case, not the rule.

There is no tenant per workflow. The mode has one, a tenant cannot. A tenant id is an attribute of
the deployment, and this adapter makes one deployment per workflow module. So two workflows of one
module cannot reach the engine in two tenants. A key which looks honoured but is ignored is worse
than a key nobody may write. So only the workflow module and the adapter have one. For the same
reason, the check which refuses a tenant the mode would ignore now runs per property key and not
once per adapter. The message has to send the developer to the line they wrote.

`Camunda7WorkflowModuleIsolationTest` holds the answer per configuration. This includes the cases
without a tenant and the name set for one module only. `Camunda7CollidingProcessIdsTest` holds the
boot which ends on the second of two modules under one process id, with the core's own support in
between, and runs both deployment orders. `TenantResolutionTest` holds the resolution over the
levels. `Camunda7StartupQuestionCostTest` holds that the answer asks the engine nothing.

### 20. A listener somebody modelled is a task, and only where the application asked for it

Version 1 let a `@WorkflowTask` method serve a `camunda:executionListener` and said so nowhere. That
matters because a model with application logic in a listener cannot be moved to another BPMS.
Version 2 deleted the reading side, so such a listener was silently not served. The engine
evaluated the expression itself. So a workflow which reached the element either failed on a name
nothing resolves, or it ran a method the application never meant for that element. The decision:
the listener is served again, behind a key which is off by default, and a boot which uses the key
says what it costs.

A served listener is a `camunda:executionListener` written as `camunda:expression` or
`camunda:delegateExpression` **whose expression names a `@WorkflowTask` method of this
application**. For example, `delegateExpression="${archiveOrder}"` is served where
`@WorkflowTask(taskDefinition = "archiveOrder")` exists, and only then. That second half keeps the
feature from taking something away. On Camunda 7 with Spring or CDI, a delegate expression is
resolved against the application context. So `${failTheJobOnce}`, naming a bean which implements
the engine's own `ExecutionListener`, is a normal Camunda 7 model. It is older than VanillaBP and
none of its business. The same holds for a `camunda:class` and a `camunda:script` listener, which
have no expression at all. None of those is read, refused or reported. Whatever resolves them keeps
resolving them, and the key is not about them. Since 2.1 a listener which names a Spring bean needs
`beans-in-expressions: true`. Without it the model is refused.

Only the task-definition route counts. `@WorkflowTask(id = ...)` names the ELEMENT, and one element
may carry a task and a listener at once. So the element id cannot say which of the two a method
means.

The adapter does not read a `camunda:taskListener` at all either. VanillaBP itself notifies the
`@WorkflowTask` method of a user task, on creation and on cancellation. A second route into the same
moment would be two mechanisms for one thing.

The key is `vanillabp.adapters.<id>.allow-listeners`, a boolean, and it is `false` unless somebody
writes it. It resolves at adapter, workflow-module and workflow level, and the most specific
configured value wins in both directions. So a module which serves its listeners can have one
workflow which does not. There is no task level. That level is keyed by a task definition, and this
key decides whether a listener becomes a task at all. So when the key is read, there is no task
definition yet to key a level by. A value written there anyway gets one guiding warning which names
the three levels that work, and the boot goes on. The Camunda 8 adapter reads exactly the same key
at exactly the same three levels. Two keys about what a model may contain, which reach different
levels on different adapters, would be the worse answer.

Where the key is off and a model has a served listener, the boot ends here in the adapter. This is
not how `allow-connectors` works. A connector asks VanillaBP to LEAVE an element alone. So the core's
wiring validation finds a task nothing serves and ends the boot by itself. A listener asks VanillaBP
to SERVE something. So without the key there is no task spec, and the validation has nothing to
miss. So the message comes from the adapter, and it names the elements, the three levels and the
cost.

Where the key is on, a listener is a task like any other one from there on. `validateTaskWiring`
asks for a `@WorkflowTask` method and ends the boot where none exists.
`validateNoUnwiredWorkflowTaskMethods` reports a method which matches no listener of any wired
process. Version 1 wired its listeners privately and had neither check.

The event is part of a listener's identity, because one method serves one event of one element. A
listener knows the two events `TaskEvent.Event` already has. `CREATED` is the modelled listener
firing, whatever moment that is. `CANCELED` is the element going away (see below). Two
served listeners of one element under ONE expression end the boot, and the message names both. One
method would serve two events, and nothing it could ask would tell it which one it is in. Version 1
decided this case with a `findFirst`. Two listeners of one element under different expressions are
fine. A method then has to name the task definition, because `@WorkflowTask(id = ...)` names the
element and cannot tell them apart. A method which declares `@TaskId` also ends the boot, because a
listener is notified and done, and the task can never stay open. A method which throws
`TaskException` is answered with the reason and not with an incident: a listener has no token to
route.

**When the element is canceled.** A listener fires at the moment the modeller picked, and at no
other. An element which an interrupting boundary event or a terminating end event takes away never
reaches a `start` listener. So without more, the method which serves it would never be told that the
work it was waiting for is gone. Version 1 had this hole and said nothing about it.

`TaskEvent.Event` does not get new values for this. No two BPMS promise a listener the same way.
This engine knows `start`, `end` and `take`. Camunda 8 knows `creating`, `assigning`, `updating`,
`completing` and `canceling` on a task listener. A common set over the two would be a promise
VanillaBP cannot keep. So the event a method really wants is in the model: one listener per event,
one method per listener.

The engine already fires an END execution listener when an element is canceled. This is how
`Camunda7TaskCancellationListener` hears a cancellation for a TASK. So the same listener serves the
listeners of an element, and `Camunda7AsyncBpmnParseListener#parseProcess` attaches it to the
elements which have one. The adapter looks at the process once, after its whole scope was parsed,
and not through a `parseXxx` method per element type. A listener may sit wherever a modeller can
select something. A method per type would be a list which falls behind the next BPMN element the
engine learns. An element the engine has no activity for is skipped. The case a modeller reaches is
a sequence flow, and a sequence flow is never canceled.

A listener the modeller put on `end` gets nothing from VanillaBP. Such a method already hears the
cancellation through its own listener, as `CREATED`, and a second report would be the same moment
twice. The Camunda 8 adapter draws the same line for the listener a modeller puts on its own cancel
moment: whoever already hears the moment is not told a second time.

An element which already has the cancellation listener keeps the one it has. Every service-like
activity has one, because the transaction boundaries put it there. A second copy would report one
cancellation twice.

Nothing is written into the BPMN for this. Decision 14 states this rule for everything VanillaBP and
its extensions attach here. What the wiring learns is written into `Camunda7TaskRegistry`. The parse
listener reads it there, under the process definition key the engine reports.
`Camunda7ListenersTest` holds which listener needs a cancellation and which one does not.
`Camunda7ModelledListenerIT` holds a boundary event which takes an element away, and the method
which hears it.

The default is off because of what serving a listener costs. A listener is where a BPMS lets an
application in at a moment the BPMS owns. Every BPMS draws that moment differently, so the model is
no longer portable. Another BPMS has no listener at this element, and a migration of the model stops
at the method which serves it. The Process-Engine-API has no listener concept at all. That is gap 16
and gap 17 of that adapter's `GAPS.md`. So every boot of a workflow module whose listeners are
served writes one framed WARN. It names each served listener, the key which switched it on, what it
costs and the way back. No key silences it. What it says stays true as long as the listener is in
the model, and a key which turns it off would only make the loss invisible.

See [Listeners somebody modelled](./README.md#listeners-somebody-modelled).

**Addendum:** decision 67 ends the start on `allow-listeners` set at task level instead of warning about it.

### 21. An extension asks this adapter, not the engine

Camunda 7 runs embedded. So an extension of this adapter runs in the same JVM, on the same execution
tree and against the same process definitions. This adapter already looked up every fact the
extension needs. Where the adapter kept that lookup private, the extension read the engine's
internals a second time. So six mechanics existed twice:

- the multi-instance walk through the execution tree,
- the way back from a process definition key to a workflow module,
- the tenant of an adapter id,
- whether the engine joins the caller's transaction,
- what a user task is called,
- the version of a process definition.

Two of the six had already drifted apart. The task definition of a user task with an EXPRESSION
form key was the written text on one side and the evaluated value on the other. So one task reached
a consumer under two identities and looked like two tasks. And on Quarkus, an engine on a data
source of its own was reported as joining the application's transaction, while this adapter
answered the opposite everywhere else.

So the mechanics are published, in `io.vanillabp.camunda7.api`. This is API of this repository, not
of the VanillaBP adapter SPI. None of it is a mechanism another BPMS shares, and a core which knew
about Camunda's execution tree would know about Camunda 7. It sits next to
`Camunda7EngineCustomizer`, which is the other half of the same idea, and it follows the same rule:
one object per configured adapter id, because two ids are two engines.

The transaction answer is the adapter's answer, and it depends on the data source, not on the
transaction manager. Quarkus builds the engine on the container's transaction manager, which does
enlist both resources. But a JTA transaction around two independent data sources is still two
commits. So an adapter id with its own data source does not join, on either platform. It is the
same answer which already makes such an id deliver repeatable tasks and name its deliveries. To
read the data source name and conclude the opposite was to read the right key and draw the wrong
conclusion.

What is published promises what it says, and nothing more. What the adapter REPORTS does not change
here. A user task without a form key still reaches the core with an empty task definition. The
rule which fills in the element id is published, not applied.

`Camunda7EngineFactsIT` and `Camunda7AdapterBootTest` hold it on Spring Boot, and
`Camunda7EngineFactsOnQuarkusTest` holds it on Quarkus. The tests in `io.vanillabp.camunda7.api`
hold what each entry point promises.

See [What an extension may ask this adapter](./README.md#what-an-extension-may-ask-this-adapter).

### 22. The multi-instance chain crosses a call activity, and the deployed model says where it may

Camunda 7 keeps the item, the index and the total of an iteration in the execution tree. That tree
does not end at a process boundary: the execution of a called process points back at the call
activity which started it. So the walk which collects the levels of a task can go on in the calling
process, and it does. A task of a called process is told the iteration its call activity sits in,
over as many levels as the models nest, and the application models nothing for it.

Whether the walk SHOULD go on is a question about the workflow aggregate, not about the model. A
called process which continues the caller's aggregate continues its business case, and the
iteration the caller stands in belongs to that case. A process with an aggregate of its own is a
business case of its own, and what the caller iterates over says nothing about it. Version 1
assumed every call activity was decomposition. This entry drops that assumption.

The core answers that question while the application starts, from what its workflow services
declare. The walk needs the answer while a workflow runs, and the core only knows what the
application declares today. So the answer travels in the deployed model. A call activity whose
called process continues the caller's aggregate gets a `camunda:property` named
`vanillabp:sameWorkflowAggregate`. It is written next to the business key of decision 5 and read by
`Camunda7MultiInstances`. This has two effects. First, an older version of a process which the
engine still runs keeps the answer it was deployed with, and the workflows still standing in it
need exactly that. Second, a call activity which names the process to call in an expression has no
note, because the model does not say which process will be called. For that case the core is asked
while the workflow runs. It is asked through the `Camunda7TaskRegistry`, to which the deployment
service hands that one answer. The start listener of a called process asks the same question there
(decisions 32 and 34). It is asked ONLY there. Where the model spells out the called process, the
answer of the deployment stands. A workflow standing in an older version keeps the answer that
version was deployed with.

**Addendum of story 2112, decided by the maintainer on 2026-11-10.** A model which version 1
deployed was never prepared, so none of its call activities has a note. The source of its
deployment tells it apart: only a source which ends with `:` and the deployment's name was written
by a VanillaBP adapter (decision 17). For the call activities of any other model the core is asked
while the workflow runs, as for an expression. The answer is kept per deployment in
`Camunda7TaskRegistry`, so the core is asked once per deployment. Without this, a task of a called
process in a workflow which version 1 started lost the iteration of its caller and ended in an
incident.
`Camunda7UpgradeFromVersionOneIT` holds it.

The values themselves are never copied anywhere. The engine holds them in the executions of the
calling process. A called process which is not told about them can still read what the model passes
it. What ends at the boundary is what this adapter REPORTS. Only there is the difference between two
business cases known.

`Camunda7MultiInstancesAcrossCallActivitiesTest` runs the shapes against an embedded engine, with
every called process in a BPMN file of its own. With the calling and the called process in one
file, the walk finds the enclosing element by chance. That is how the missing model of the caller
stayed hidden from version 1 until this entry was written.

See [The iteration a called process runs in](https://github.com/vanillabp/camunda7-adapter/wiki/Configuration#the-iteration-a-called-process-runs-in).

### 23. A wake-up which arrives while the next wait is decided still ends that wait

Camunda's acquisition loop reads its "a job was added" flag into the cycle which just ran. Then it
asks the strategy how long to wait, and clears the flag after that. A wake-up which arrives between
those two steps sets a flag nobody looks at any more. A wake-up which arrives a moment later races
the point where the loop starts to listen on its monitor. The engine lives with both and pays an
idle interval for them, five to sixty seconds. That is fair, because the next cycle is never far
away.

Decision 18 changed what that costs. The wait this adapter decides on reaches to the next due date.
Where the engine holds no job at all, it reaches a year. So the same lost wake-up is no longer a late
cycle. It is a job which never runs, with no incident, no log line and no metric to show it. It
hurts exactly the application the sleep was built for: one which is quiet until somebody gives it
work.

A limit on the wait does not solve this. A limit trades the whole saving for a probability and
leaves the loss in place, only smaller. And nobody ever questions again the number somebody picked
for it. The solution is that this loop keeps a wake-up flag of its own. It is set whenever somebody
asks the executor to wake up. It is cleared where a cycle begins, before any engine is asked for
jobs. And the loop refuses to suspend while it is set. So everything written after a cycle read the
database ends that cycle's wait, and the wait does not swallow it. At worst a wake-up costs the
cycle which is already running.

Two smaller things follow. First, the flag is set BEFORE the executor's own flag, and read AFTER the
loop announced that it is listening. That is the opposite order, so one of the two sides always
sees the other, and there is no window left to make narrow. Second, a cycle which the context
reports as woken keeps the engine's own timing and does not use a due date. The wake-up says that a
job was written after the acquisition read the database, so the due date it asked for is older
than the job.

Camunda 8 and the Process-Engine-API have no acquisition loop of this kind. Their tasks are pushed
or polled per subscription, and neither computes a wait from a due date. So neither has the window
this entry closes.

`Camunda7WakeupInTheGapTest` writes the job from inside the window itself and asserts that the job
runs. It also asserts what the strategy decides for a cycle somebody woke. It watches the job
through a bean of the engine and does not ask the engine. Every question to an embedded engine is a
command, and its commit wakes the acquisition. So a test which polls the engine wakes the sleep it
measures.

### 24. A start is the application's own where the ID already has an aggregate - superseded by decision 28

*Superseded by decision 28: a workflow started past VanillaBP no longer keeps the business key it
was started with. The id of a workflow is the id of its workflow aggregate, the application assigns
it, and a key VanillaBP did not write is refused. Decision 28 says why and what replaced the parts of
this entry which still hold. The entry stays because code and messages pointed at it.*

On Camunda 7 the business key IS the workflow aggregate's ID. When the application starts a
workflow, `Camunda7ProcessService` writes the ID into the key. Every other part of this adapter
reads the key back as the ID. So a key names an aggregate, and it says nothing about who started the
workflow.

The listener on a timer, signal or conditional start event used to return as soon as the instance
had a key. Measured against a running engine, that assumption fails in three ways. A process whose
only start event is a timer can be started through `startProcessInstanceByKey` with any key. So can
a process with a signal start event. And a conditional start the engine performs itself has a key
whenever the caller of `evaluateStartConditions` named one. In all three cases no aggregate was
built and nothing was logged. The first task of that workflow then failed with "no workflow
aggregate of class ... was found". That message blames a deleted aggregate for a workflow which
never had one. The job retried until it became an incident.

The rule which replaced it is the one question Camunda 7 can answer: a start is the application's
own where the ID already has an aggregate. The key travels to the core as the name of the instance.
The core looks for an aggregate with that ID, and the answer says which case it was. An aggregate
which existed belongs to the application's own start, or to a workflow taken over from version 1,
which has its ID in the business key and nowhere else. An aggregate which was created belongs to a
workflow somebody started past VanillaBP. It is created under that key, so the workflow keeps the
name it was started with. That case is worth one INFO line, once per workflow. Otherwise the
application would only hear of the workflow when its first task arrives.

This costs one load of the aggregate per start the BPMS initiates, where the early return cost
nothing. A signal broadcast which starts many workflows pays it per workflow. For that price we get
the only reliable answer there is. And a start which is followed by a task loads the aggregate a
moment later anyway.

One case is refused and not repaired: a key which cannot be an ID of that workflow aggregate, such
as a text where the ID attribute is a number or a UUID. VanillaBP would have to give the workflow an
ID of its own and overwrite a key somebody chose. This destroys the name the starter works with.
Nothing is written, and the message names the instance, the key and the two ways out. This adapter
raises no incident of its own. The engine retries the start and then raises one, as it does with
any start which fails.

Two things stay invisible, and we know it. First, a key which happens to look like the ID of an
existing aggregate attaches that workflow to it without a word. Nothing here can catch it, because
catching it needs two values which name the instance, and Camunda 7 keeps one. Second, an
application which deletes an aggregate while its workflow still runs looks like a foreign start at
the next start of the same ID which the BPMS initiates.

`Camunda7ForeignStartIT` starts all three kinds from outside, holds the application's own start
against them, and reads the message of the refused one. See
[The start of a workflow](./README.md#the-start-of-a-workflow-and-workflows-which-ended).

### 25. The migration fallback names no version for its removal

*Merged into decision 1 on 2026-10-12, before the 2.0 release.* It said that no version is named
for the removal of the migration fallback, and how a reader watches the fallback instead.

### 26. A served listener is told when its element is canceled, through the listener the engine already fires

*Merged into decision 20 on 2026-10-12, before the 2.0 release.* It said how a served listener
hears `CANCELED`: through the END execution listener the engine already fires when an element is
canceled.

### 27. An event subprocess does not start a workflow

A workflow starts when the BPMS creates an instance of a BPMN process. At that moment there is no
workflow aggregate, so VanillaBP asks the application to build one. Every start event the engine
fires by itself needs a `@WorkflowStartedByBpms` method. That is what this adapter means by a start
of a workflow.

The start event of an event subprocess is not such a start. The engine fires it inside a workflow
which is already running, and that workflow has the aggregate it was started with. Building one
here would give one workflow two aggregates. And the application would hear that a workflow
started, long after it did.

So this adapter counts a start event only where the process itself holds it. Walking up to the
enclosing process is not enough. That walk gives the same answer for a start event at any depth of a
model. Once every start of a workflow had to be served by a method, no model with an event
subprocess booted any more.

The rule also covers the start event of a plain embedded subprocess. BPMN allows only a none start
event there, and this adapter does not report a none start event anyway. So nothing changes for
such a model. One rule for every nesting is shorter than two.

Two places read a start event, and both follow the rule. The deployment reads the BPMN model and
tells the core which starts a process has. The parse listener sees the scope in which the engine
parses a start event, and the engine draws the same line there: a start event whose scope is not a
process definition becomes a scope start event. So the listener which builds an aggregate goes onto
the start events of the process and onto no other.

`Camunda7EventSubprocessStartsNoWorkflowTest` holds both halves, and that the event subprocess still
takes over a running workflow. Four models of the integration tests have such an event subprocess,
and the applications around them boot again.
See [The start of a workflow](./README.md#the-start-of-a-workflow-and-workflows-which-ended).

### 28. The business key is the name VanillaBP gave the workflow, and only that

The id of a workflow is the id of its workflow aggregate. The application assigns it in the
`@WorkflowStartedByBpms` method, and nobody else does. On Camunda 7 that id is kept in the BUSINESS
KEY. The rule itself, and what the core does with it, is decision 69 of
`adapter-platform-integration`.

This supersedes decision 24 of this repository. Decision 24 said the opposite: a workflow somebody
started past VanillaBP kept the business key it was started with. The aggregate was built under that
key, so the workflow kept the name its starter worked with. That is no longer true. A key VanillaBP
did not write is refused, and the message says that VanillaBP names a workflow.

Decision 24 was right about the one thing Camunda 7 can answer: a start is the application's own
where the id already has an aggregate. It was wrong about what to do with a key which names no
aggregate. Taking over such a key made the starter the one who names the workflow. From then on two
parties named workflows. An id is a value of the workflow aggregate like any other, and decision 69
of the platform had already handed the aggregate to the application. So the key follows the id, not
the other way round.

The refusal costs nothing anybody wanted. Somebody who starts a VanillaBP process through
`startProcessInstanceByKey` with a key of their own gets an incident. Its message tells them to use
`ProcessService` or to leave the key alone. Without the refusal, they would get a workflow which
quietly carries a name the application never chose.

The listener now sits on every start event. Decision 5 says that this adapter edits the model it
deploys, and what limits each edit. The start listener used to go on timer, signal and conditional
start events. Now it goes on every start event the PROCESS itself holds, including the plain one and
the message one. This follows from the rule. Anybody with access to the engine can start any of
these processes, so the kind of start event says nothing about who started this instance. The state
does:

- a business key whose workflow aggregate exists is a start of the application's own,
- no key at all is a start past VanillaBP,
- a key nothing carries is refused.

One instance with no key is nobody's foreign start. A call activity which names the process to call
in an expression has nothing to carry the caller's name. So the instance it starts arrives here
without one. Where the called process works on the caller's workflow aggregate, the listener hands
the core the caller's name and writes it into the instance, and no start past VanillaBP is reported.
That is decision 32. A start event of an event subprocess stays out, as decision 27 says, because it
fires inside a workflow which already runs.

A process this application does not serve is left alone. An embedded engine holds every definition
deployed against its database. That includes the processes this application does not claim and the
processes of another application. Since decision 43 the parse listener puts the start listener on
the start events of a claimed process only. The listener still asks before it reports. A process
which no workflow service of this application serves is none of VanillaBP's business, and the
listener returns. Without that question, the core would be asked to name a workflow it has no
workflow service for, and the engine would retry the start until it becomes an incident.

The cost is one execution listener per start event in the parsed process definition, and one load
of the workflow aggregate per start of a workflow. The listener runs inside the engine's own
transaction. So the load hits the same persistence context the start already uses, and the first
task of the workflow reads the same aggregate a moment later anyway.

Two things stay invisible, and we know it. First, a key somebody chose which happens to be the id of
an existing workflow aggregate attaches that instance to it without a word. Nothing on Camunda 7 can
catch that: catching it needs two values which name the instance, and Camunda 7 keeps one. Second,
an application which deletes a workflow aggregate while its workflow still runs makes the next start
of that id look like a foreign one. Both were in decision 24, and both still hold.

`Camunda7ForeignStartIT` walks every case against a running engine.
See [The start of a workflow](./README.md#the-start-of-a-workflow-and-workflows-which-ended).

### 29. Compensation is reported although this engine starts the handlers one after the other

The core warns about a BPMN process which can hold more than one token while its workflow aggregate
has no version attribute. Compensation now belongs on that list. A throw event which compensates two
finished activities starts both handlers, and each handler is a normal workflow task which writes
the same aggregate. This adapter reads its model for this. For every throw event which starts more
than one handler, it reports `CompensationSpec(throwEventId, handlerIds)`.

We first measured what this engine really does, because a message has to say what is true.

It was measured on 2026-09-27, against the embedded engine of Camunda 7.24 on H2, with the model
`api/compensation-facts.bpmn` and the test `Camunda7CompensationTokensTest`. The model has two
service tasks, a compensation boundary event and a handler on each, and one compensation throw
event.

- The engine creates both compensating executions before it signals any of them. While the first
  handler runs, its parent execution has two children, so the workflow holds two tokens.
- It signals them one at a time. The second handler starts once the first one returned. No two
  handlers were inside their delegate at the same moment, in any of the three setups measured.
- The order is not stable. The engine sorts the compensation subscriptions by their creation time,
  which is a `java.util.Date`, and `Collections.sort` is stable. So two activities whose
  subscriptions were created in the same millisecond are compensated in the order they ran in, not
  in the reverse order. Both orders showed up in the same test within an hour. This is not a
  deviation we report. The wiki already says it: VanillaBP promises nothing about the order of
  compensation.
- The adapter sets `asyncBefore` on every service task, and the flag IS set on the handlers. The
  engine ignores it there. It starts a compensation handler with `executeActivity`, outside the
  normal flow, where no job is created. One job existed at a time, and the whole compensation ran in
  the transaction of the throw event.
- With the job executor running, both handlers ran on one thread.

The last two points of the measurement describe the engine without the adapter, see decision 77.

So on this engine, two compensation handlers made of service tasks never write the aggregate at the
same moment.

The adapter reports it anyway. The check asks whether the process can hold more than one token, not
whether two threads are inside a handler. Both compensating executions exist from the moment the
throw event runs. A forking parallel gateway gets the same answer here. There the job executor also
serialises the exclusive jobs of one workflow, and the adapter still reports the gateway.

And a handler which WAITS keeps its token while the next handler is started. Two compensation
handlers drawn as user tasks are open at the same time. The application completes them in two
transactions which may overlap. If compensation were left out because the everyday case is a
service task, the check would be quiet about the case which really loses a write.

The wording of the core's message follows the measurement. It says the handlers can be open at the
same time, not that they run in parallel.

### 30. A call activity leaving the workflow module is reported, and the error code stays as it is

VanillaBP scopes everything per workflow module, including a BPMN error code. The code a
`TaskException` raises is built from the module of the process whose task raised it. The codes
written in a model are rewritten with the module whose file declares them. So when a call activity
calls a process of ANOTHER workflow module, the called process raises its code under its own
module's prefix. The error boundary event of the call activity waits for the caller's code, and the
error finds nothing to catch it.

Such a call is possible through exactly one attribute, and only on this BPMS.

Under `use-prefix`, a static `camunda:calledElement` is rewritten with the CALLING module's prefix
while the model is prepared. So it can only ever name a process of that module. Under `by-adapter`
there is no prefix. This engine resolves a called element in the tenant of the calling instance,
which is the calling module's tenant. `camunda:calledElementTenantId` overrides that tenant, and that
is the one door out.

A called element given as an expression is the application's own string and can name anything. No
deployment can resolve it, so the adapter says nothing about one.

On Camunda 8 this door does not exist. `zeebe:calledElement` has a process id and nothing else, so
the cluster always resolves it in the tenant of the calling instance. That adapter says so where its
code is built, and reports nothing.

What the adapter does about it: the deployment warns once per call activity which names a foreign
tenant. The warning names the call activity, the tenant, why the error finds nothing to catch it,
and the two ways out. Either let the called process end normally and report its outcome in a
variable the caller branches on. Or move that process into this workflow module.
`Camunda7CrossModuleCallActivityTest` holds the message.

It is a warning and not a refusal, because such a call runs. A called process which raises no BPMN
error is a model somebody may well have meant. Ending the boot over it would take a working
application down for a defect it may not have.

The code is not built from the CALLER's module instead. That would be a second rule for one
identifier, decided by the call activity a workflow happened to come through. Both processes would
then carry a name neither of them wrote. The developer who modelled the error is the one who can
answer it, and the boot is where they read about it.

### 31. A handler is held against the iterations around its own task, not against the whole process

When a model is deployed, this adapter refuses a `@WorkflowTask` method which reads the item of a
multi-instance element for which the model hands over no item. It used to read the elements without
an item PROCESS-WIDE, and then ask the core, per task, which of them a method wants. Camunda 8 has
always read the chain of iterations around the task instead. So the two adapters gave different
answers to one question, and this entry picks one.

The chain wins. A handler gets the item of the rounds its own element runs in, and of nothing else.
So an element in another branch of the same process cannot reach it, whatever that element names.
Refusing over such a pair ends the boot of an application which does nothing wrong. And the message
would name an element the developer cannot connect to the task. The process-wide reading was the
wider net, and everything it caught beyond the chain was a false catch.

So `Camunda7MultiInstanceItems.elementsWithoutAnItem` is gone.
`refuseHandlersWantingAnItemTheModelHasNot` walks the chain of each task through
`elementsWithoutAnItemAround`. The version catalog already used that method for a version the engine
still holds, so a task is now read one way in both directions.

A method which declares `@MultiInstanceElement` for an element it never iterates in is no longer
refused. It gets `null` at runtime, and neither adapter says a word about it. That is a different
defect. The element may well name its item. To find the defect, the core has to compare what a
method asks for against the chain the adapter read, and that is a roadmap row of its own.

The other half of the same question was the shape of a compensation finding for a held version.
Should a version which a BPMS only still holds report its compensation in the shape the deployed
model uses ("this throw event starts these handlers")? Or flat, among the other elements which can
put a second token into a workflow?

It stays flat, in both adapters. The shaped report exists because a developer reads which throw
event starts which handlers and then redraws the model. Nobody can redraw a version the BPMS already
holds. What is left to say about it is that its workflows can hold more than one token, and the
flat list says that. The shape would need a second method on `ProcessVersionCatalog`, and that
method would only add a sentence nobody acts on. Both adapters say so where the flat list is built.

### 32. A called process named by an expression is asked about while it runs

Camunda 7 hands a called process no business key, and this adapter keeps the workflow aggregate's
id in the business key. Decision 5 closes that gap in the model. The deployment writes
`camunda:in businessKey="#{execution.processBusinessKey}"` onto a call activity whose called process
works on the aggregate of its caller, and nowhere else. A process with an aggregate of its own must
not get the caller's identity.

A call activity which names the process to call in an expression has nothing this answer could be
written onto. The model does not say which process will be called, so the deployment cannot tell
the two cases apart. Such a call activity used to be left alone. Measured against the engine, that
model did not run. The called process reached the application with no name. The core read that as a
start past VanillaBP and refused it with "no `@WorkflowStartedByBpms` method builds a workflow
aggregate for it". That is the wrong advice. Writing that method would build a second workflow
aggregate, and the called process would then run beside its caller's business case instead of in
it. The outbox retried the refusal fifty times, and the workflow never moved. The same model runs on
Camunda 8, where the aggregate's id is a normal process variable which the cluster copies into the
called instance. So one model behaved differently on two engines.

Now the answer comes while the workflow runs. The start listener of the called process reads the
call activity which started the instance out of the execution tree. It asks the core whether caller
and called process work on one workflow aggregate. Where they do, it writes the caller's name into
the instance. Where they do not, nothing is inherited, and the start stays the start it looks like.
The start of a called process is not reported to the core (decision 44). The listener still hands
the caller's name on.

There were three other ways, and none of them works.

The cheap one is to always write the business key. It trades a loud failure for a quiet wrong
answer. A called process with an aggregate of its own would then get the caller's id. A lookup of
that id in the called process' own persistence then either finds nothing and refuses, or finds a row
with the same id and attaches the instance to business data it has nothing to do with. Decision 28
already names that last case as the one thing Camunda 7 cannot catch. Creating it on purpose is a
different matter.

The second way is to evaluate the model's own expression again inside an injected business-key
expression. This keeps everything in the model. But it evaluates the application's expression
twice, it breaks on a `calledElement` which mixes literal text with an expression, and the scoping of
decision 3 has to rewrite it again. Too clever for one attribute.

The third way was to leave the behaviour alone and write the difference into both READMEs. Then the
portability of a model is a promise which only one engine keeps. An application writes this model on
purpose, so the difference would be the first thing a reader of both adapters finds.

The cost is one question per start of a called process which arrives without a name. The core
answers it from a map it filled while the application started. The adapter asks through
`Camunda7TaskRegistry`. The deployment service hands the core's answer to it, the same way it
already hands over the process versions, so nothing new reaches the listener.

Decision 22 keeps the answer about a shared workflow aggregate in the deployed model. The reason is
that the multi-instance walk starts from an execution, and the core was not at hand there. That is
why a call activity named statically has its note, and `Camunda7MultiInstances` reads that note.
The start listener is built with the core and can ask. So the business key crosses a call activity
which the model names in an expression. When this was decided, the walk still ended there. That was
a difference between the two mechanisms, not between the two engines. Decision 34 closed it by
handing the walk the same registry.

`Camunda7CallByExpressionIT` runs the same called process, reached both ways, against the engine.
`Camunda7CalledProcessStartTest` holds the four cases the listener tells apart.

### 33. A decision named by an expression gets the prefix in front of the expression

Under `use-prefix`, the decisions of a workflow module are deployed under ids with a prefix. The
`camunda:decisionRef` of the business rule tasks which call them gets the same prefix. A
`decisionRef` written as an expression used to stay exactly as the application wrote it, because the
model does not say which decision a run will pick. Now the prefix is written in front of it, the
same as for the `camunda:calledElement` of a call activity. Camunda 7 reads the attribute as one
expression. The text in front stays text, and the engine looks up the prefixed id of whatever the
expression returns.

We measured against the engine before changing anything. `Camunda7DecisionByExpressionTest` deploys
one model twice, once scoped and once not. The decision of the module is next to it, and the parse
listener of this adapter is in the engine, so the business rule task runs in a job of its own as it
does in an application. Without a prefix, the run reaches the decision and the task writes its
result. Under `use-prefix` the job failed with "no decision definition deployed with key
'creditRating' and tenant-id 'null': decisionDefinition is null". The engine retries such a job and
leaves an incident. So the workflow stops at that task, and the application sees a model which never
gets past it. Nothing warned about it while the module was deployed. The wiring check leaves a
business rule task with a `decisionRef` alone on purpose, because the engine serves it, not the
application.

The other way was to report the case at deployment, and we did not take it. It would refuse a model
this mode can carry, and the engine does carry it: the measurement above shows the composed
expression. It would also make `use-prefix` the one mode in which a decision cannot be picked at
runtime, while Camunda 8 does the same thing with the same model (decision 55 of the Camunda 8
adapter writes the prefix into the `decisionId` of a `zeebe:calledDecision`). Both adapters now
answer the same for the same file, and a portable model needs that.

The application loses a reference out of its own module. The expression always resolves inside the
prefix of the module whose model has the task. `use-prefix` already had that limit for a decision
named by a literal, and the README says so in its `Decision tables` section. A module which has to
reach a decision somebody else deployed stays with `by-adapter`.

This follows decision 3 and decision 5. Decision 3 says the identifiers which the engine resolves
across definitions are scoped. Decision 5 says the adapter only changes a model in ways its author
can predict. The prefix in front of an expression is the same change the author already sees on a
call activity.

### 34. The multi-instance chain crosses a call activity named by an expression

Decision 22 keeps the answer about a shared workflow aggregate in the deployed model. For a call
activity which names the process to call in an expression, there was nothing to write it onto. So
the walk ended at such a call activity, the way it ends at a foreign aggregate. Decision 32 made the
business key cross it, by asking the core while the workflow runs. The deployment service hands the
one answer to `Camunda7TaskRegistry`, and the start listener of the called process reads it there.
The walk could have asked the same way, but it did not. So one model reported the iteration of its
caller on Camunda 8 and reported none here. `Camunda7MultiInstanceByExpressionIT` measured that
before anything was changed. In one model and one run, the four calls of a call activity named by
an expression reported `nothing`, and the one call of a call activity named by its id reported its
level.

This entry closes the gap. The walk asks the core through the same registry, and only where the
deployment could not answer. Where the model spells out the called process, the note written when
that model was deployed stands, and nobody asks again. So a workflow standing in an older version
of a process still gets the answer that version was deployed with, whatever the declarations of the
application say today. That is the part of decision 22 this entry leaves alone. Both mechanisms use
one method for it, `Camunda7CallActivities.continuesTheCallersWorkflowAggregate`, for a pair of
running executions. So the business key and the iteration cannot give one pair of processes two
answers.

The other way was to write the caller's chain into the called instance as a process variable, the
way the Camunda 8 adapter writes `vanillabpMiParents` as an input mapping. That needs no core while
the workflow runs, and it would answer for every reader of the walk. But it also copies the core's
answer into a place where an application can read and overwrite it. Camunda 8 pays for that with
three test cases about a model which writes that variable itself. The core's answer is the one
source of this truth, so the adapter asks it and does not copy it.

A reader of the walk which holds no registry still ends at such a call activity. That is any caller
of `Camunda7MultiInstances.of(execution)` or `of(engine, executionId)` outside this adapter. Such a
caller should use the overloads which take a registry. When this was decided, the Camunda 7 adapter
of the business cockpit was the second such reader. It reads the walk for the details of a user
task, and now passes the registry it gets through `Camunda7EngineFacts`.

### 35. A compensation runs in one transaction, and the deployment says so - superseded by decision 77

*Superseded by decision 77: each compensation handler has a transaction of its own now, and the warning is gone.*

Decision 5 lets this adapter write `asyncBefore` and `asyncAfter` on every service-like task. This
gives each of them a job, and so a transaction of its own. A compensation handler is the one place
where the engine does not follow. It starts such a handler outside the normal flow, where no job is
created. So all the handlers of a throw event run in the transaction of that event. The promise
holds everywhere else. This is the exception next to it, and the deployment names it.

Measured on 2026-10-01 against the pinned engine 7.24.0 by `Camunda7CompensationTokensTest`, with a
throw event which compensates two finished service tasks. Both handlers ran in the same command
context, which is the engine's own unit of work, and one commit covered both of them. The two
activities they compensated ran in a transaction each. So the flags do work where the engine makes
a job of an activity. And when one handler threw, the other one had to do its work again. The
engine rolled the whole compensation back, counted one retry off the single job and ran both
handlers again on the next attempt. Decision 29 had read the jobs and the thread on 2026-09-27, and
those numbers did not change. The command context, the commit and the retry are new.

It is a warning, not a refusal. The model is right, and no flag of this adapter changes what the
engine does. So ending the boot would stop an application which did nothing wrong. A reader can
change the handler. That is why the message asks for a handler which may run twice, and for work
the engine cannot roll back to stay out of it. It names the throw event and the handlers it starts,
because the cost grows with their number. With five handlers and their side effects in one
transaction, the work of the first four is only as safe as the fifth.

This decision does not answer whether the adapter should make up for it. The flag the adapter
writes at parse time IS the hook this engine offers, and the engine ignores it there. So anything
beyond that would be VanillaBP running the compensation instead of the engine. Whether it should is
a separate question with its own roadmap row. This decision only says what the engine does and what
the deployment says about it.

Camunda 8 hands out a job per handler, so the same model is expected to run in a transaction per
handler there. We took that from the way the Camunda 8 adapter reads the model. It is not measured
on a cluster, and only a run against a cluster would settle it.

### 36. A user task nothing serves is named in a claimed process, and nothing is refused - superseded by decision 42

*Superseded by decision 42: a user task of a claimed process now needs a `@WorkflowTask` method or the line `implemented-externally=true`, the INFO line is gone, and the core holds the rule for all adapters. Version 1 did ask for the method, so the sentence above saying that nobody used to say a word about it was wrong as well.*

*The split it draws between a claimed process and one nobody claims goes further with decision 43: the parse listener does not add the user-task listeners to a process nobody claims either.*

A user task of this engine runs without a `@WorkflowTask` method. The engine creates the task, it
stands in a task list, somebody finishes it, and the workflow moves on. That is why the core hands
a user task over as an OPTIONAL spec, and `validateTaskWiring` filters those out before it asks for
a method. Nobody used to say a word about it. So an application which drew a notification into its
model and forgot the method found out in production, if at all.

From now on the deployment names such a task. It does so once per BPMN process, at INFO, while the
model is wired, and only for a process which a `@WorkflowService` class of this application claims.
The message names each element, the name the modeller wrote on it, its form key or that it has
none, and the method which would serve it. At the end it says that a model whose user tasks are
worked only through a task list needs no change.

This is not the refusal Camunda 8 has. Decision 53 of the Camunda 8 adapter refuses a user task
which a job worker serves in a claimed process. Its reason is what that shape costs: the cluster
hands out a job, nothing fetches it, and the workflow stands at the element with no incident and
nothing in any log. Camunda 7 has no such shape. Every user task here belongs to the engine, and only
the application can be missing.

So the rule is the same where the two engines can be the same, and it stops where the engine stops.
We take over the split. A process this application claims is a process it is responsible for. A
process nobody claims is somebody else's model, which reached this engine because of the file it
sits in. We do not take over the level. A refusal would end the boot of an application whose model
is right. That would be stricter than the core, whose own field says a handler is optional. A WARN
would be the same claim in a quieter voice, on every boot, for a model nobody has to change. The
third option is a report which only speaks where the process is claimed. It says the one thing
which may be news, without asking anybody to act on it.

We rejected a refusal like the one Camunda 8 has for its own case. It would refuse the plain
Camunda 7 model of version 1, and of every application which works its user tasks through Camunda's
Tasklist. There is nothing to fix in such a model. A flag to switch the refusal off would be a flag
for the normal case.

A WARN instead of an INFO says that something needs attention. Here the model may be exactly what
the modeller meant. A warning on every boot for a correct model is how a log teaches people to skip
warnings.

The Camunda 8 adapter also says it for an unclaimed process, and it has a reason there: the workflow
of an unclaimed process really does stand at the element. Here nothing stands, and no method of
this application was ever meant to serve those tasks. The core already names the unclaimed
processes of a workflow module once, and that is the right place for it.

The check could also sit in the core. The core holds `optional` and knows which method serves which
spec, so it could name the unserved optional specs of a claimed process once for all adapters. Two
things speak against that for this release. First, the way out differs per BPMS, and the message is
only worth reading where it is concrete. Here it is a form key. On the Process-Engine-API it is an
external form reference. On Camunda 8 it is a form definition of a task which Camunda manages.
Second, the core only sees the specs an adapter chose to hand over. A Process-Engine-API user task
without an external form reference never becomes a spec at all. So the core could not name the
case which loses the most. A report in the core would also change the Camunda 8 adapter's boot
output, and this entry does not touch that.

This leaves the Camunda 8 adapter open. It stays silent about the same case for a user task which
Camunda manages and whose external form reference no method names. So three adapters say two
different things about one situation. Closing that is either one more story for that adapter or the
report in the core described above. Whoever takes it should start from this entry.

Camunda7UnservedUserTasksTest holds the message, the element without a form key, both keys a
method may be wired by, the silence about an unclaimed process, and that the line is an INFO.

### 37. The expressions of a model are reported for the model being deployed, not for the versions the engine still holds

The core is told the expressions of a process while that process is wired. So what it hears is the
model this application version brings. The engine keeps the older versions, and workflows still run
on them. Those models are not read for this.

There is a way to read them. `Camunda7ProcessVersions` walks the models the engine holds for
`concurrentTokenElementsOfVersion`, and the same walk would answer this question. So the question
here is what such a message would be worth.

An old model says nothing new. An expression which reads a path reads the same path in every
version which has it, and the message names the element, the place and the expression. The
difference is that nobody can act on an old model. A model in the engine cannot be edited. The
deployed model is where a developer writes the plain getter the message asks for. And the workflows
on the old version run out on their own. A warning about them would ask for work nobody can do.

There is a second reason: the count. The message ends with how many of the expressions of this
process name a variable and nothing else. This number tells a developer how far their model is.
Counting the held versions as well would count the same expression once per version, and the
number would no longer mean what it says.

`ConcurrentTokenCheck` asks about held versions for a reason this check does not have. A parallel
gateway which the newest model dropped keeps forking every workflow which started before, so the
finding only exists in the old version. An expression is not like that. It is read where the model
has it, and that is the model being deployed.

Whoever wants the held versions in the message needs a separate piece of work. The place to hook it
in is `Camunda7ProcessVersions`.

### 38. A user task reports the multi-instance levels a service task in its place reports

Camunda 7 notifies a `@WorkflowTask` method about a user task from a task listener. A task listener
gets a `DelegateTask`, not an execution. The multi-instance walk of decisions 22 and 34 needs an
execution. So the context built for a user task gave the SPI default of
`TaskInvocationContext#getMultiInstances`, which is an empty map. Every other kind of task reported
its levels, and the same model reports them on Camunda 8. So one model answered two ways again.

We measured against the pinned engine 7.24.0 before changing anything. A `DelegateTask` gives access
to the execution its task waits on. That execution is an `ExecutionEntity`, and from it the walk
reports both the enclosing multi-instance subprocess and the own round of a multi-instance user
task. It answers while the task is created and while it is cancelled.
`Camunda7MultiInstancesAtAUserTaskTest` holds both.

The gap cost more than an empty map. A named `@MultiInstanceElement("...")` parameter does not
become `null` where the level is missing. Instead the core refuses the call, the task listener
fails, and the engine rolls back the transaction which creates the user task. Measured by
`Camunda7MultiInstanceByExpressionIT#aUserTaskIsToldTheIterationItRunsIn` against the unchanged
adapter: the workflow never got past its start, and the outbox kept retrying the refusal,
twenty-five times in that one run. A `@MultiInstanceElement(resolverBean = ...)` parameter is the
silent half of the problem, because the resolver can read an empty map.

So the user-task context asks the walk the same way the service-like context asks it, with the
registry of its engine. The registry is what crosses a call activity which names the called process
in an expression (decision 34). The user-task context now has the registry instead of the adapter
id and the datasource flag it used to get. It reads those two from the registry.

Nothing of decision 22 or 34 changes. The walk is the same walk, and the question about the
workflow aggregate is the same question. Its third reader now holds the registry which the other
reader in this repository already held.

### 39. A delivery is recorded in both datasource modes, and only the deduplication differs

*Merged into decision 6 on 2026-10-12, before the 2.0 release.* It said that a delivery is recorded
on both kinds of datasource, and that the two modes differ only in the deduplication.

### 40. A workflow is served from the model of its own version

Camunda 7 evaluates the expressions of the model a workflow was started with. Two versions of a
process may name different expressions at the same element. For a process the application
deploys, the adapter used to know the tasks of that one model and nothing else. A workflow of an
older version then asked for the old name, and the adapter did not know it. The lookup by element
then found the task of the newer version at the same id. So that workflow ran a method its own
model never named. It did so when the old method was still there. And it did so when the old method was removed, although
the startup check had just said that the workflow would end in an incident.
`Camunda7HandlersOfTheOwnVersionIT` measured it for a task wired by `camunda:expression`, a task
wired by `camunda:delegateExpression` and a listener written as `camunda:expression`. All three ran
the method of the newer version.

So the lookup asks for the tasks of the process definition a workflow runs on. The registry reads
that model the first time a workflow of the definition asks. It uses the extraction a deployed model
goes through, and it keeps the answer. A definition never changes, so the answer never gets out of
date. The model comes from the execution itself, out of the engine's deployment cache. The task
listener of a user task and the listener which reports a cancellation ask the same way.

There were two other ways. The first was to wire every version the engine holds while the
application starts, as `wireTheVersionsHeldUnder` does for a declared process id. That would
register the old names, so the lookup by name would find them. But it keeps every version in one
list, so the lookup by element can still cross versions. And decision 10 asks that a start does not
grow with the number of versions. The second way was to put the version into the key of the
registry. That needs the same model read and ends up as this decision with more code. Reading per
definition is exact. It costs one read per version a workflow really runs on. And it also covers a
version which another node deployed after this one started.

A model the extraction refuses gets no task at all and one warning, the same way decision 13
handles a held version under a declared id. Its workflows then end in an incident at their next
task.

What the application sees when a method of an older version is missing does not change. The core's
check of held versions reports it while the application starts, and the workflow ends in an
incident at that task. The incident names the task definition, the element and the version. Only
the method of the newer version no longer runs in its place. A listener whose method is gone is no
longer a VanillaBP listener. So the engine evaluates its expression itself, and the incident names
the expression.

`Camunda7TasksOfTheOwnVersionTest` holds the lookup. `Camunda7HandlersOfTheOwnVersionIT` holds the
upgrade against a running engine.

### 41. A standard loop is refused in a claimed process, and a held version is warned about while workflows run on it

#### What was decided

Camunda 7 does not run a standard loop. An activity with `standardLoopCharacteristics` deploys
without a word and runs once. The workflow moves on, and the engine writes nothing above DEBUG
about it. Measured on 7.24 by `Camunda7StandardLoopTest`: `BpmnParse` reads only
`multiInstanceLoopCharacteristics`. A model which counts on the loop does its work once, and
somebody finds out in production.

So the deployment first reads the model for the marker, at any depth of its subprocesses. It
answers in two ways:

- A BPMN process which a `@WorkflowService` class claims does not deploy. The message names the
  activity, the process, the workflow module, and what the engine does with the marker. It also
  names the two forms which really repeat an activity: a loop in the sequence flow, or a
  multi-instance element with `@MultiInstanceElement`, `@MultiInstanceIndex` and
  `@MultiInstanceTotal`.
- A version the engine already holds is never refused, because nobody can change it. Where
  workflows still run on it, the start of the workflow module logs a WARN. The WARN names the
  version, the activity and how many workflows are on it. A version no workflow runs on any more is
  skipped. The model is read first, and the workflows are counted only where the model has the
  marker.

A process nobody claims is not looked at (decision 43). It is somebody else's model. Ending the boot
over it would take the application down for a process it does not run.

#### Why

We accept the price on purpose: a model which deployed in version 1 does not deploy any more. The
upgrade is the moment when somebody can still change the model, and the refusal is how they learn
that the loop never ran. The Camunda 8 adapter refuses the same model the same way. So both
adapters agree, and a migration from Camunda 7 to Camunda 8 does not stop at a model which was just
as wrong here.

This is a rule which refuses a model. If it came after the 2.0 release, it would stop an
application which boots today. That is why it comes with 2.0.

`Camunda7StandardLoopRefusalTest` holds the refusal, the unclaimed process which is not looked
at, the multi-instance element which must deploy, and the WARN about a held version with and
without workflows on it.

See [A standard loop is refused while deploying](https://github.com/vanillabp/camunda7-adapter/wiki/Deviations#a-standard-loop-is-refused-while-deploying).

### 42. A user task needs a method or a line, and an external task may pass with the line

Supersedes decision 36. On 2026-10-07 the platform decided two things. Every task of a claimed BPMN
process needs a `@WorkflowTask` method or the property `implemented-externally=true`. And the core
holds that rule for every adapter (decision 119 of `adapter-platform-integration`). This entry says
what it means for this engine.

**User tasks.** Decision 36 let a user task without a method pass and named it once at INFO. It was
based on a wrong reading of version 1, which it said never spoke about such a task. But version 1
did: `TaskWiringBpmnParseListener.parseUserTask` (1.5.0) made every user task a connectable, and
Camunda7TaskWiring.wireTask called `super.wireTask(connectable, false, ...)`. So the boot ended
with "No public method annotated with @WorkflowTask is matching task". Version 2 now does the same.
It offers the property for a user task which a task list works off on purpose. The INFO line and
Camunda7UnservedUserTasks are gone. The adapter still hands a user task over with `optional` set.
Now this only says "user task": the core asks for no method in a version the engine only still
holds.

The core's message replaces the adapter's. It names the form key as the task definition and both
ways to mark the task. So what decision 36 said about a concrete message per BPMS still holds.

**External tasks.** A service task wired by `camunda:topic` is served by whatever polls the topic,
and that is never this adapter. Deploying one used to be refused, with no way out for an
application which does run such a worker. Now the adapter asks the core whether the task is marked
(`WorkflowTaskWiring.isImplementedExternally`). A marked task goes to `validateTaskWiring` like any
other task, with the topic as its task definition. So the core refuses a method next to the line,
and warns about a line which no model needs. No part of this adapter subscribes to the topic. An
unmarked task is refused as before, and the message now names the line as the third way out.

**Listeners.** The engine itself resolves an execution listener whose expression no method names,
for example a Spring bean. Such a listener stays none of this adapter's business. Only the
listeners a method serves reach the core, now through `BpmnTaskSpec.listener(...)`. So a method
which names the element id no longer counts as serving a listener on that element.

`ImplementedExternallyTest` of the platform holds the rule. In this repository,
`Camunda7ListenersReportTest` holds the refused and the marked external task. The integration tests
mark the user tasks they leave without a method.

### 43. The parse listener changes only a process the application claims

Proposed by story 937. Decided by the maintainer on 2026-10-07.

On 2026-10-07 the platform decided, in a decision of `adapter-platform-integration` of its own,
that a process nobody claims is not supported. The core ends the start over a deployed process
which no `@WorkflowService` class claims. The exception is a process the application marks with
`vanillabp.workflow-modules.<module>.workflows.<process>.implemented-externally=true`. What this
adapter does with the processes it meets follows from that.

**The parse listener.** The engine runs `Camunda7AsyncBpmnParseListener` for every model it parses:
the ones this application deploys, and the ones somebody else deploys into the same database. It
used to change all of them: the `asyncBefore`/`asyncAfter` flags, `asyncBefore=false` on a user
task, the cancellation listener, the start listener on every start event, and the built-in
user-task listeners. Now it changes a process only where the application claims it. It asks
`Camunda7TaskRegistry#claimsTheProcessDefinition`. That method finds the workflow module through the
way back which the deployment registered, and then asks the core's
`WorkflowTaskWiring.isClaimedByAWorkflowService`. A definition this adapter did not deploy has no
workflow module to be found under, so it is never claimed. A process somebody else deployed keeps
its flags exactly as modelled, and so does a marked process of this application.

The way back is registered at the very start of `wireBpmn`, for a claimed process and for one
nobody claims, because the engine may parse a model as soon as it is deployed. The declared ids of
a renamed process are claimed. So the versions the engine still holds under them keep their flags.

A definition without a tenant is found by its key alone, and that key may be the key of a claimed
process. So the key leads to a workflow module only where the module deploys without a tenant. A
module which deploys into a tenant owns no definition without one. Somebody else may deploy a
process without a tenant under the id of such a module's process. That process is not claimed: it
gets no listener, and a start with a business key is not refused. A module which deploys without a
tenant finds its definitions by the key as before. `Camunda7ForeignProcessUnderAClaimedIdTest`
holds this.

**`wireBpmn`** returns right away for a process nobody claims. No task is collected, no external
task is refused, no standard loop is warned about, no listener is registered, and no start message
is reported.

**The start listener** also asks `Camunda7TaskRegistry#isClaimedByAWorkflowService`. It now sits only
on the start events of a claimed process, so the question is a guard and not the rule.

**Version 1.** Its `TaskWiringBpmnParseListener` (1.5.0) was a custom pre-parse listener of the
engine. A custom pre-deployer set the workflow module id from the name of EVERY deployment. So the
listener also ran for models which other applications deployed, flags included. For such a model it
then asked for a workflow service and threw "No bean annotated with @WorkflowService", and the parse
failed. So version 1 did not run a foreign process on its engine at all. Version 2 runs it as
modelled. The upgrade note says so.

This adds to decision 5 (what the adapter changes), 28 (a process this application does not serve
is left alone) and 41 (the WARN about a standard loop in a process nobody claims is gone).
`Camunda7UnclaimedProcessesAreLeftAloneTest` holds a claimed, a marked and a foreign process in one
engine.

### 44. The start of a called process is not reported, but the listener still hands the caller's name on

The platform decided that a called process is not a workflow of its own (decision 124 of `adapter-platform-integration`,
story 949). Its start and its end do not reach the application. The core tells an adapter which processes these are:
`BpmsInitiatedStartInvoker#startsAWorkflowOfItsOwn` and `WorkflowEndedInvoker#workflowEndedHandlerExists` answer
`false` for a process which the application declares only in `secondaryBpmnProcesses` and deploys a model for.

**The end.** The parse listener already asks `workflowEndedHandlerExists` before it attaches the end listener. So a
called process gets no end listener now. Nothing in this adapter had to change for that. Before, the extended
`Camunda7CallByExpressionIT` measured two `@WorkflowEnded` calls per workflow: one at `CBEC_End` of the called
process and one at `CBE_End` of the caller. Now it measures one.

**The start.** The start listener stays on every start event the process holds (decisions 27 and 28), including the
called process. It has a second job there. A call activity which names its process in an expression leaves the
caller's name to this listener (decision 32). So the listener asks `startsAWorkflowOfItsOwn` when it fires. Where
the answer is `false`, it writes the caller's name into the instance if it has to, and reports nothing.

The other way was to leave the listener off the called process at parse time. That would have broken the call by
expression, because nothing else gives that instance its name.

The tests: `Camunda7CallByExpressionIT` asks for exactly one end per workflow, for a call by id and for a call by an
expression. `Camunda7CalledProcessStartTest#aCalledProcessIsNoStartOfItsOwn` holds that the name is handed on while
nothing is reported.

### 45. A value of a called process is read under the called process' own id

Proposed by story 950. Decided by the maintainer on 2026-10-09.

On 2026-10-09 the platform decided, in a decision of `adapter-platform-integration` of its own,
that a task belongs to the BPMN process which contains it. For a task of a called process, that is
the called process. This adapter followed the rule where the engine hands a task to the
application. It did not follow it where the application calls the process service. A process
service belongs to the process at the top, so its requests name that process, and the adapter used
that id for everything it read.

**The serialization format.** The format of a nested shared value is configured per BPMN process
(`vanillabp.workflow-modules.<module>.workflows.<process>.adapters.<id>.serialization-format`).
These calls write values into the process instance which waits: completing or cancelling a task,
completing or cancelling a user task, pushing for a task, and correlating a message. The adapter now
reads the format under the process which that instance runs. It finds the process from the
instance's process definition and tenant, through the way back the deployment registered
(`Camunda7TaskRegistry#resolve`). Where it cannot tell, it uses the process of the call, as before.
It cannot tell when the instance is gone, when the process was not deployed by this adapter, or
when several instances wait for one message. The task path, `Camunda7WorkflowTaskBehavior`, already
read the format of the task's own process. So both ways now agree.

**A push without a task.** `aggregateChanged(aggregate)` wrote only into the instance of the
process at the top. In Camunda 7 a called process is a process instance of its own, with variables
of its own. So a conditional event waiting in the called process never saw the push. Measured on
2026-10-09 with Camunda 7.24 in memory: a conditional event behind an event-based gateway in the
called process stayed waiting. The push now also writes into every called instance which continues
the aggregate, each in the format of its own process. A called instance continues the aggregate
where it has the same business key. The deployment passes the key on exactly where caller and
called process share the aggregate (decision 5). The walk stops at a called process with an
aggregate of its own, because what that process calls belongs to its own aggregate.

**The viewer.** `getProcessDefinitions` reported the latest deployed version of every called
process, which is the version a call activity would call next. So a workflow which waits in an
older version was drawn with a model it never ran. Now it reports the version the called instance
runs or ran on. It reads it from the history, and at history level `none` from the called instances
which still run. A call activity which has not called anything yet still reports the latest
version. With history level `none` and a history context, the running called instance is now
checked against the root of the workflow. This is the same check the history path always made.
Without it, any called instance id showed its definition to whoever passed it.

**What stays.** The local variable which a correlation id is compared with keeps its version-1
name, `<primary bpmnProcessId>-<messageName>`. This also holds where the message is caught in a
called process. The models set that variable, so a new name would be one which no existing model
sets. The wiki page `Configuration` explains it with an example.

`Camunda7SettingsOfACalledProcessTest` holds the format and the push.
`Camunda7ViewerOfACalledProcessTest` holds the viewer.

### 46. A bean or a shared attribute named like a task definition ends the start, and VanillaBP's EL resolver stays last

Camunda 7 resolves a top-level EL name by asking its resolvers one after the other, and the first answer wins. The
adapter adds its own resolver at the END of that list, on Quarkus and on Spring Boot. Before it, the engine asks its
process variables, and on Spring Boot the beans of the application context. Version 1 had the same order.

So a name which is a task definition AND a bean, or a task definition AND a process variable, reaches the bean or the
variable. The `@WorkflowTask` method never runs, and nothing says so. For a bean this was already true in version 1.
For an attribute of the workflow aggregate it is new: version 1 read attributes in its own resolver and asked for the
task first. Since decision 1 every shared attribute is a process variable, so it now answers before the task.

**The order stays.** A task wired by its element id answers every name which is evaluated while an execution sits at
that element (`Camunda7TaskConnectable#applies`). With VanillaBP's resolver first, an input mapping `${amount}` at such
an element would run the handler instead of reading the variable. That breaks a correct model to protect a wrong one.

**The start ends instead.** `wireBpmn` checks every task and listener of the model this boot deploys which the engine
reaches through an expression. User tasks are not among them: a form key is not evaluated as an expression. A task
definition ends the start if a Spring bean has its name (the same `containsBean` the engine's resolver asks), or if
the aggregate shares an attribute of that name with the engine. The core answers which attributes are shared, under
this adapter's sync mode. Quarkus puts no beans into the engine's expressions, so there only the attribute counts.
The message names the task definition, the BPMN process, the element, the workflow module, and the bean with its class
or the attribute. It also names the ways out: rename the task definition, rename the bean or the attribute, or do not
share the attribute. Since 2.1 a bean counts here only with `beans-in-expressions: true`. Without the key the engine
does not ask the beans, and the method runs.

**What the start cannot see.** A process variable which the model or the application creates while a workflow runs.
It is not checked at runtime either. The documentation names the case instead. A model the engine already holds from
an earlier version is not checked. Nobody can change it any more.

Camunda 8 has no such collision. A task there is a job type, and no expression is resolved to find its worker.

### 47. The tables of an engine are compared across adapter types, too

Proposed by story 984. It follows decision 129 of `adapter-platform-integration`, stated here from
this adapter's side.

Two `camunda7` ids are the same engine if they share the datasource and the table prefix.
`Camunda7InstanceIdentity` compares them, and the platform hands this adapter only the ids of its own
type. The forks CIB seven and Operaton use the same tables. A fork adapter is generated from this
code, so it would compare only its own ids, too. A `camunda7` id and a fork id on the same tables
would pass both checks. Then each job executor runs the jobs of the other engine, and nothing fails
at startup.

**The adapter answers `getAddressedSystem()`.** The platform compares that answer for every id,
across types. This adapter builds it from the same `Camunda7InstanceIdentity` as the check of its
own ids, so both checks agree on what "the same tables" means. The key starts with the words
`embedded engine tables` and names the datasource and the prefix. It contains no type and no
`camunda`, so the generated fork adapters build exactly the same key. The advice in the message names
`data-source-name` and `table-prefix`, the same two ways out as the check of one type.

**The reserved datasource name `default` counts as no name.** Before, `data-source-name: default`
and an id without a name were two different datasources to the check, although both mean the
application's datasource. Now both are the same, in the check of one type and in the key.

The check of one type stays as it was, with its own message. It runs first.

### 48. The IDE learns every key from the metadata of the Spring Boot jars, and a test keeps it complete

Built by story 993 on 2026-10-21.

An IDE offers the keys of `application.yaml` and marks a key it does not know. It reads them from
`META-INF/spring-configuration-metadata.json` in the jars of the application. Until this story the
adapter shipped no such file, so every key of the adapter looked unknown. Version 1 had none either.

Both Spring Boot modules, `spring-boot` and `spring-boot-webapps`, now write the file in two parts:

- The configuration processor writes one entry for each map of the overlay class
  (`VanillaBpCamunda7Properties`, `Camunda7WebappsProperties`): `vanillabp.adapters` and, in
  `spring-boot`, `vanillabp.workflow-modules`. Each entry names the type of the map's values. The
  processor never describes the keys below a map key, because the application chooses that key. An
  IDE which follows the value type finds the keys there, for every adapter id, workflow module,
  workflow and task. We expect IntelliJ IDEA to do this, but nobody tried it in an IDE yet.
- `additional-spring-configuration-metadata.json` is written by hand. It describes every key of the
  adapter level once more, under the adapter id `camunda7`. That is the id which needs no `type`
  key. These entries are the only place where a key gets a type, a
  description and a default which every IDE shows. The
  metadata format has no name for "any id", so the levels below a workflow module cannot get entries
  of their own. A key which is also read there names those levels in its description instead. A map
  inside the adapter level, `engine-plugins`, is described as one entry with its type, like the
  processor does.

`EveryKeyIsKnownToTheIdeTest`, one in each module, walks the overlay class the way the binder does.
It fails when a key has no entry, when an entry describes a key nobody reads, and when a type or a
default in the file differs from the code. So a new key needs its field in the overlay of both
platforms and its entry in the file, or the build is red.

`vanillabp.ignore-suspended-process-definitions` has no entry. It is a system property or an
environment variable, not a key of `application.yaml`.

The platform also writes an entry `vanillabp.adapters`, with a type of its own. Which entry an IDE
uses when several jars describe the same name was not tried in an IDE. The Quarkus modules need
none of this: they are Quarkus extensions, and their build writes a description of every key into
`META-INF/quarkus-config-doc/`.

**Addendum:** decision 69 changes the sentence about `vanillabp.ignore-suspended-process-definitions`.
The key has an entry now, because the overlay binds it.

### 49. Every map of the Quarkus configuration names its key, with the names all adapters share

Built by story 995 on 2026-10-28.

The Quarkus module is a Quarkus extension. Its build writes a description of every key into
`META-INF/quarkus-config-doc/quarkus-config-model.json` (see decision 48). A map is a level where
the application chooses the key, for example an adapter id. Quarkus writes such a key as a name in
quotes. Without help it takes the name of the Java method. So the file showed
`vanillabp.adapters."adapters".engine-plugins."engine-plugins".properties."properties"`, and nobody
could tell from it what to write there.

Now every map of `VanillaBpCamunda7Properties` carries `@ConfigDocMapKey`. The platform and every
adapter use the same names. The first three are also the names which the platform wiki writes in
angle brackets, for example `<adapter-id>`:

|        Map        |         Name         |
|-------------------|----------------------|
| `adapters`        | `adapter-id`         |
| `workflowModules` | `workflow-module-id` |
| `workflows`       | `bpmn-process-id`    |
| `tasks`           | `task-definition`    |
| `enginePlugins`   | `plugin-name`        |
| `properties`      | `property-name`      |

So the key above now reads
`vanillabp.adapters."adapter-id".engine-plugins."plugin-name".properties."property-name"`.

`EveryMapKeyHasANameTest` reads the file which the build wrote. It fails when a map key has a name
which is not in this table. So a new map needs the annotation, or the build is red.

The Quarkus Tools plugin for IntelliJ IDEA (by Red Hat, checked in version 2.6.1) does not read this
file. It finds the keys in the `@ConfigMapping` interfaces themselves and writes every map key as
`{*}`. So the names help the generated documentation and everybody who reads the file. They do not
change what this plugin offers while you type.

### 50. The adapter switches FEEL to the engine's older implementation by a key, not by application code

Built by story 2018 on 2026-10-28.

An application which runs the Operaton adapter next to this one gets two versions of the FEEL
engine library `org.camunda.feel:feel-engine`. With Operaton's version first on the class path,
the Camunda 7 engine does not start. Decision 8 of the Operaton adapter has the measurement and the
fix: the application excludes the library from this adapter, and the Camunda 7 engine evaluates
decisions with its older FEEL implementation. Camunda calls that `dmnFeelEnableLegacyBehavior`.

Until now the second step needed a `Camunda7EngineCustomizer` in the application. So application
code touched `ProcessEngineConfigurationImpl`, and the blueprints forbid any API of a BPMS in
application code. Now the key `vanillabp.adapters.<adapter-id>.dmn-feel-legacy-behavior` does it.
The default is `false`, which is how version 1 behaved.

**Only the adapter level exists.** The setting belongs to the engine, and one engine serves every
workflow module of the adapter id. A value per workflow module or per workflow could not be kept.

**A failed start names the fix.** When building the engine throws, `Camunda7DmnFeelLegacyBehavior`
looks for a `LinkageError` from the package `org.camunda.feel` among the causes. That is a
`NoSuchMethodError` when the wrong version comes first, and a `NoClassDefFoundError` when the
library was excluded but the key was not set. If the key is not set, the start ends with a message
which names the exclusion and the key. With the key set the engine does not use the library, so a
failure is passed on as it is.

The Operaton adapter is generated from this code, so it gets the key with its next sync. An
application next to Camunda 7 does not set it there, because Operaton keeps the library.

### 51. On Quarkus, an engine on a named datasource and the application's datasource may not both be without XA

Built by story 2046 on 2026-10-30.

On Quarkus, an engine on a named datasource joins the same JTA transaction as the application's
datasource. Its job loads and saves the workflow aggregate there, and the platform's outbox and
delivery log write there. Narayana takes in only one datasource without XA per transaction. The
second one fails with `Exception in association of connection to existing transaction`. Then the
task handler has run, but the engine's job rolls back (`ENGINE-11001`), and the job is tried again.
A start through the outbox fails the same way and is repeated without end.

Nothing shows this before the first task runs. So the boot checks it. The engine producer stops the
boot if all of this holds for a `camunda7` adapter id:

- the id runs on a named datasource (`vanillabp.adapters.<id>.data-source-name`, not `default`),
- that datasource has `quarkus.datasource.<name>.jdbc.transactions: enabled`, which is Quarkus'
  default,
- the application has a second datasource with `enabled` as well. That is the default datasource
  if there is one, and the datasource of Hibernate ORM (`quarkus.hibernate-orm.datasource`).

The message names the adapter id, both datasources and both keys. Making either side an XA
datasource is enough, because Narayana takes one datasource without XA next to XA datasources.
`transactions: disabled` is not checked. Such a datasource never joins a transaction, so it does
not cause this failure.

The boot stops and does not warn. A configuration which the check stops does not work today: every
task of that engine is rolled back after its handler ran. A configuration without a second
datasource still boots, for example an application whose only datasource is the engine's and whose
outbox is on MongoDB. An engine on the default datasource is not checked, because its transaction
has one datasource only.

Spring Boot is not affected. There the engine on its own datasource commits through a transaction
manager of its own, bound to that datasource.

Places which describe this, for the citation once the entry has its number:

- `quarkus/runtime/.../Camunda7EngineProducer.java`, the class Javadoc and `transactionWithoutXa`
- `README.md`, "Quarkus (JVM mode only!)", the paragraph "On Quarkus, at most one of the two
  datasources may be without XA", and the comment at `data-source-name` in "Configuration"
- `quarkus/deployment/src/test/.../Camunda7NamedDataSourceWithoutXaTest.java`,
  `Camunda7XaOnTheApplicationDataSourceTest.java`, `Camunda7OnlyANamedDataSourceTest.java`
- the wiki page "Configuration", section "Quarkus" under "Choosing the datasource"

### 52. A task of a suspended instance is reported to the extensions

Proposed by story 2074. The rule itself is decision 134 of
`adapter-platform-integration`: the one call to an extension while workflows
run is synchronous, isolated and has no outbox. This entry says what this adapter does with it.

- `Camunda7SuspendedWorkflow` reports through the core's `SuspendedWorkflowReporter` just before it
  refuses the call (`Phase.CALL`) or lets the outbox entry wait (`Phase.WAITING`). That covers the two
  phase-one checks, the two questions of phase two, and the two nets for a suspension between the
  question and the command. The record carries the process instance id of the execution or the task,
  as the workflow id.
- `isPhaseTwoFailureRepeatable` does not report. It knows neither the task nor the instance.
- A report which fails is logged, and the adapter throws what it would have thrown anyway.
- The Operaton and CIB seven adapters get this only through `bin/sync-from-camunda7.sh`.

**Tests.** `Camunda7SuspendedWorkflowIT` holds one report per refused call and the reports of a waiting
entry, against a real embedded engine.

**Where it is cited.** javadoc of `Camunda7SuspendedWorkflow`, the wiki page `A-suspended-workflow`.

### 53. A correlated message waits for its workflow for the message time-to-live, as on Camunda 8

Proposed by story 2060. Decided by the maintainer on 2026-10-30 and 2026-10-31.

**Why.** This adapter continues after every user task in a job of its own. So completing a user task
does not mean that the engine waits at the next event when the call returns. A correlation planned
right after the completion was dispatched a few milliseconds later, found no subscription, and was
skipped with a WARN. The message was lost. Camunda 8 does not have this gap, because the cluster
keeps a published message for its time-to-live. The question "is the next wait state reached yet?"
cannot be answered by looking at jobs either. A job before the event covers `asyncAfter` only, not
an `asyncBefore` at the catch event, a parallel branch or a timer before it.

**What holds.** `message-time-to-live` exists here with the key, the meaning and the four levels of
the Camunda 8 adapter: adapter, workflow module, workflow, message. The message level is a map of
its own under `workflows.<bpmn-process-id>.messages.<message-name>`, not the task level. The value
is read for the process whose model waits for the message, the way the Camunda 8 adapter reads it:
the process of the call if its own model waits, otherwise the one other process of the workflow
module whose model does, otherwise the process of the call. The resolution lives in the overlay of
this adapter, on both platforms.

- **Not set, or zero:** phase one refuses a correlation nothing waits for, where the application
  made the call. That is what version 1 did, and it stays the default. Zero at a more specific level
  switches the waiting off again. A value below zero ends the boot with a message which names every
  such key.
- **Above zero:** phase one checks only the model. A message which no deployed model of the
  workflow module waits for fails at the call. A model which names a message by an expression keeps
  the check silent, because the name is unknown, not absent.
- **Phase two without a subscription, time-to-live not over:** `PhaseTwoRetryLater`. Nothing has
  reached the engine at that point. The wait grows with the time already waited, from 100
  milliseconds to 30 seconds, and never goes past the time-to-live. The time-to-live counts from
  the moment the correlation was planned (`PhaseTwoRequest#plannedAt()`), and it is the deadline of
  the entry, which replaces `vanillabp.outbox.wait-for-visibility-at-most`. The platform adds both
  in its own decision 135, as an addendum to its decision 49.
- **Time-to-live over:** `PhaseTwoPermanentFailure`. Its message names the message, the aggregate,
  the time-to-live and the time waited. The outbox blocks the entry and keeps that reason.

A time-to-live is a value somebody configures, not an implicit retry.

**A new map key name.** The message level adds the map key `message-name` to the shared names of
decision 49, the name the Camunda 8 adapter uses for the same level.

**Order.** An entry which is not due yet is passed by the later entries of the same workflow. So a
waiting correlation holds up nothing, and a later operation of the workflow may reach the engine
before it. That is the meaning the buffer of a Camunda 8 cluster has, and it is wanted.

**No deduplication window.** On Camunda 8 the time-to-live is also the window in which a message id
removes duplicates. Here the outbox dispatches every entry once, so nothing has to be deduplicated.

**What it costs.** On an engine with a datasource of its own, a crash between the correlation and
the outbox marking the entry as done dispatches it again. With a time-to-live, that repetition finds
nothing waiting, waits out the time-to-live and ends blocked, although the message was delivered.
On the application's datasource the correlation and the mark commit together, so this cannot
happen there.

**Tests.** `Camunda7MessageTimeToLiveIT` (Spring Boot) and the time-to-live tests of
`Camunda7WorkflowLifecycleTest` (Quarkus) run on a real engine: a completion and a correlation
right after it, a waiting correlation which holds up no later completion, a time-to-live which runs
out, a time-to-live of zero which refuses at the call, and (Spring Boot) a message no model waits
for. `MessageTimeToLiveResolutionTest` holds the four levels and the refusal of a negative value,
`Camunda7WaitForASubscriptionTest` the growing wait.

**Where it is cited.**

- javadoc of `Camunda7ProcessService` (class, `checkCorrelation`, `correlateMessage`) and of
  Camunda7MessageTimeToLiveResolver
- `README.md`, section "A message which comes before the workflow waits for it"
- wiki pages `Configuration` and `Transactional-behavior`
- the Operaton adapter and, through the sync, the CIB seven adapter carry the same entry

### 54. Addendum to decision 53: the platform resolves the message time-to-live

Proposed by story 2062.

This is an addendum to the entry of story 2060. That entry stays as it is, except for one sentence: "The
resolution lives in the overlay of this adapter, on both platforms." That is no longer true.

**What changed.** The four levels of `message-time-to-live` and the choice of the process whose model
waits are the same on Camunda 8 and in the Camunda 7 family. So the platform resolves them for every
adapter (`MigrationAdapterProperties#messageTimeToLive` and `MessageTimeToLiveResolver` in the adapter
SPI). This adapter hands it the processes whose deployed model waits for the message, and reads the
answer. The overlays of both platforms do not bind the key any more.

**What stays here.** What the engine makes of a value:

- Nothing configured is zero. Phase one refuses a correlation nothing waits for, as in version 1.
- Zero at a more specific level switches the waiting off again.
- A value below zero ends the boot. `Camunda7ProcessService#refuseNegativeMessageTimesToLive` names every
  such key, from the list the platform gives it. The message is the same as before.

**What an application sees.** The keys, the levels and the messages are the same. One thing is new: a
`message-time-to-live` written at a task ends the boot, with a message which says where it belongs.
Before, the line did nothing.

**Tests.** `MessageTimeToLiveResolutionTest` holds the refusal of a negative value and zero as "off".
`Camunda7MessageTimeToLiveIT` (Spring Boot) and the time-to-live tests of `Camunda7WorkflowLifecycleTest`
(Quarkus) still run on a real engine. The levels are tested in the platform.

**Where it is cited.**

- `README.md`, section "A message which comes before the workflow waits for it"
- wiki page `Configuration`
- the Operaton adapter and, through the sync, the CIB seven adapter carry the same entry

**Addendum: the key names no adapter, and its widest level is the workflow module.**

Added by story 2062 after the platform moved the key. Everything above stays, except the levels.
`message-time-to-live` is written without an adapter ID at three levels:

```text
vanillabp.workflow-modules.<m>.message-time-to-live
vanillabp.workflow-modules.<m>.workflows.<w>.message-time-to-live
vanillabp.workflow-modules.<m>.workflows.<w>.messages.<message-name>.message-time-to-live
```

The platform ends the boot for a line at the application, below `adapters.<id>` at any level, or at a
task, and names these keys. Nothing configured is still zero here, and a value below zero still ends the
boot. `refuseNegativeMessageTimesToLive` now reads every written value, because no value belongs to one
adapter any more. The old keys were never in a release, so there is no transition.

**Second addendum: only the workflow modules this adapter serves.** Since the key names no adapter, a
value would reach every adapter of the application. So `refuseNegativeMessageTimesToLive` reads
`messageTimesToLiveWrittenFor(adapterId)`: the values of the modules whose prioritized adapters, or those
of one of their workflows, name this adapter. A module which migrates to another BPMS is checked by both
adapters. `MessageTimeToLiveResolutionTest#aModuleOfAnotherAdapterIsNotChecked` holds it.

### 55. A task of a suspended workflow is asked about before the engine is, and a suspension waits

Proposed by story 2070.

**Why.** The engine refuses every answer to a task of a suspended process instance. It throws
`SuspendedEntityInteractionException` from `TaskService#complete`, from a BPMN error and from the signal
of a parked execution. That type extends `BadUserRequestException`. So before this entry two things went
wrong:

- Phase one checked only that the task exists. A task of a suspended instance passed, and the caller's
  transaction committed.
- Phase two then met the engine's exception, and `isPhaseTwoFailureRepeatable` called it permanent, like
  every `BadUserRequestException`. The outbox blocked the entry after one attempt, although the same
  answer would go through once the instance is activated again.

Version 1 threw the engine's exception at the call of the application. Its successor is the exception of
the SPI, `io.vanillabp.spi.process.WorkflowSuspendedException`, which every adapter of a BPMS that can
suspend throws for the same case.

**What holds.**

- **Phase one** reads the suspension state from the query it runs anyway: the execution a `@TaskId`
  task is parked at, or the user task. `Execution#isSuspended` and `Task#isSuspended` answer it, so the
  check costs nothing extra. A suspended one throws `WorkflowSuspendedException` in the caller's
  transaction. That covers `completeTask`, `cancelTask`, `completeUserTask` and `cancelUserTask`.
- **Phase two** asks the same before it touches the engine, for the same reason it asks whether the task
  is still there: a failing engine command marks the dispatcher's transaction rollback-only. A suspended
  one is answered with `PhaseTwoRetryLater`, with a window of 30 seconds. Nothing has reached the engine
  at that point. The entry waits as long as the instance is suspended. Each answer names a deadline just
  behind its own window, so `vanillabp.outbox.wait-for-visibility-at-most` does not block the entry of
  an instance which is suspended for a long time. Deleting the instance ends the wait as well: the next
  attempt finds the task gone.
- **An engine exception which slips past the question**, because somebody suspended the instance
  between the query and the command, is turned into the same `PhaseTwoRetryLater`. And
  `isPhaseTwoFailureRepeatable` answers `true` for a cause chain which carries the exception, before it
  looks for `BadUserRequestException`. The type is matched by its simple name, so the code stays the
  same in the forks of the engine.
- **What is suspended** is decided by the engine, per execution. A called process instance has an id of
  its own and is not suspended with its caller. A process definition suspended without
  `includeProcessInstances(true)` leaves its running instances alone. The adapter reads the state of the
  task it is asked about and adds no rule of its own.

**Tests.** `Camunda7SuspendedWorkflowIT` on a real engine: a task and a user task of a suspended
instance are refused with the SPI exception and go through after the activation, and a completion whose
suspension committed together with it waits in the outbox with no attempt used, then goes through after
the activation. `Camunda7AwarenessTest#aSuspensionIsRepeated` holds the classification.

### 56. Version 2 is published as `io.vanillabp`, version 1 stays `org.camunda.community.vanillabp`

Proposed by story 2083.

**Why.** Until now this adapter was built and released from the Camunda Community Hub. Its groupId
was `org.camunda.community.vanillabp`, and the release went out through the release parent and the
secrets of the hub. Two things made that path a dead end for version 2:

- The namespace `org.camunda.community` on Maven Central belongs to Camunda. Only the hub holds the
  login for it, and a repository of the vanillabp organisation cannot read the secrets of the hub.
  Publishing under that groupId from here needs Camunda, and a question to Camunda about it has had
  no answer for weeks.
- VanillaBP releases all its repositories together, through the release train of
  `maven-release-parent`. A train is one deployment to Maven Central with the login of the vanillabp
  organisation, which owns `io.vanillabp`. It cannot carry an artifact under `org.camunda.community`.

Changing the groupId costs users nothing now. Under the old groupId Maven Central holds only version
1 (up to 1.6.0). Version 2 renames the artifacts anyway (`camunda7-spring-boot-adapter` becomes
`camunda7-adapter-spring-boot`), so every user edits the dependency at the step to version 2 in any
case. After the release of 2.0 the same change would break every user, so it happens before it.

**What holds.**

- Every artifact of this repository has the groupId `io.vanillabp`. The artifactIds do not change.
- The root POM inherits `io.vanillabp:release-parent`, like the forks of this adapter. Snapshots go
  from `main` to the snapshot repository of Maven Central with the profile `central-portal`. A
  release runs `release.yaml` and, with a train, hands its bundle to `release-train.yaml` of
  `maven-release-parent`.
- Version 1 stays `org.camunda.community.vanillabp`. It lives on the branch `maintenance/1.x` of
  `camunda-community-hub/vanillabp-camunda7-adapter` and, if ever needed, releases from there
  through the hub.
- There are no relocation POMs. A version 1 coordinate points at version 1 code, and nothing of
  version 2 was ever published under the old groupId on Maven Central. Snapshots of version 2 under
  the old groupId exist only in two GitHub Packages registries, and nothing new goes there.

**Addendum:** see decision 65.

### 57. A release raises its VanillaBP dependencies on the release branch

Proposed by story 2088. Asked for by the maintainer on 2026-11-05.

**Why.** `main` depends on SNAPSHOTs of spi-for-java, the platform and the other VanillaBP
repositories until those are on Maven Central. Raising them on `main` before a release does not
work: a pull request with `2.0.0` cannot get green checks before `2.0.0` is uploaded, and the
rulesets need green checks.

**What holds.**

- Every release workflow of a repository which depends on another VanillaBP repository runs
  `release-versions.sh raise` of `vanillabp/maven-release-parent` on its release branch, after its
  own version is set and after the bundles of the train are read, before the build. Each
  `x-SNAPSHOT` of an artifact of a group `io.vanillabp*` which the repository does not build becomes
  `x`, in a literal version or a property. The Business Cockpit's adapters get the cockpit version
  the same way. Nothing outside `io.vanillabp*` changes, and the own version does not change.
- `x` comes from the bundles of the train, which the script reads from the zips that
  `release-train.sh prepare` downloaded, not from `~/.m2/repository`: that may come from the cache
  of an older run. Without a train, or if the train does not have it, `x` must be on Maven Central.
  The rule is `x-SNAPSHOT` to `x`, never "the newest release".
- If one version is missing, nothing changes and the release stops before any tag, branch, pull
  request or bundle. The message names the artifact and the repository which builds it.
- The script edits the POMs as text. The versions plugin is not used: the bundles of a train hold no
  `maven-metadata.xml`, so the plugin does not see their versions, and `update-properties` takes the
  newest release (`2.0.0-8.10` for `2.0.0-8.8-SNAPSHOT`).
- Before that, `release-versions.sh unpublished` stops a release whose version Maven Central has
  already. Below that line every release, with a train or without, moves an existing tag of the same
  version, replaces `release/<version>` and reuses its open pull request.
- The workflows download the script at a fixed commit of `maven-release-parent`, in the workflow
  variable `RELEASE_VERSIONS_SH`, not from `main`. It is a commit and not a tag: no tag of
  `maven-release-parent` holds the script yet, and a tag like `2.0.1` would be the tag the next
  release of the parent writes itself. When a release of the parent holds the script, its tag may
  replace the commit. *Changed on 2026-12-11:* the workflows download the script from `main`, so a
  fix of it reaches every repository at once.

**Where it is referred to.** `.github/workflows/release.yaml` (camunda7-adapter, cibseven-adapter,
operaton-adapter, hazelcast-shared-election-cache, adapter-platform-integration, the cockpit
adapters), `.github/workflows/release.yml` (business-cockpit), `.github/workflows/deploy.yaml`
(camunda8-adapter) and the release workflow of businesscockpit-camunda8-adapter; README of
maven-release-parent, section "Versions in a release"; `RELEASE-2-0-GATE.md`, "Ablauf am
Release-Tag", step 2.

### 58. The engine keeps the history level and the ids of version 1

Proposed by story 2103. Decided by the maintainer on 2026-11-09.

**Why.** Version 1 did not build the engine itself. Camunda's Spring Boot starter built it, and
the starter sets the history level `full` and the `StrongUuidGenerator`. This adapter builds the
plain engine, and the plain engine uses `audit` and the `DbIdGenerator`. The engine writes its
history level into the database on its first start, and `HistoryLevelSetupCommand` compares it on
every later start. So a database which version 1 set up did not start with version 2:
`historyLevel mismatch: configuration says audit and database says full`. That hit every
application of version 1 which never set the level itself, and that is almost all of them. The
only way past it was an engine plugin, which is engine code in the application. Decision 50 says
why application code should not touch the engine.

**What holds.**

- **History level:** the key `vanillabp.adapters.<adapter-id>.history-level`. The default is
  `full`, as in version 1. Allowed are `none`, `activity`, `audit`, `full`, `auto` and the name of
  a level which an engine plugin or an engine customizer adds (`customHistoryLevels`). The engine
  decides which names it knows, because a plugin adds its levels only while the engine is built.
  Anything else ends the start with the list of the allowed values. The old name `variable`, which
  the engine still reads as `activity`, is refused as well. Only the adapter level exists, because
  the setting belongs to the engine, and one engine serves every workflow module of the adapter id.
- **A level which differs from the database** ends the start with a message of the adapter. It
  names the key, the configured level and the stored level, and it offers `auto`. The engine's
  own exception stays its cause. The engine has no exception type for this case, so the adapter
  looks for the start of its message.
- **Ids:** the adapter sets the `StrongUuidGenerator` itself, without a key (`set-by-adapter` in
  `client-configuration-inventory.yml`). New ids are UUIDs again, so a database of version 1 keeps
  one form of ids, and several engines on one database do not compete for blocks of ids. An
  application which wants the `DbIdGenerator` sets it with an engine plugin. `camunda-engine`
  declares `java-uuid-generator` as `provided`, so this adapter declares it itself.
- **Quarkus** gets the same two defaults, although version 1 had no Quarkus adapter. An
  application should get the same engine on both platforms.

An engine plugin or an engine customizer still runs after the adapter, so its values win.

**Addendum of story 2119, decided by the maintainer on 2026-11-10.** For the id generator the
sentence above holds for an engine plugin only together with the key
`vanillabp.adapters.<adapter-id>.allow-plugins-to-change-adapter-settings`. Without the key a plugin
which sets another id generator ends the start. Decision 61 says why. The history level is not
affected: a plugin may still add a level, and its value wins.

**Tests.** `Camunda7HistoryLevelTest` (core, real engine on H2) holds the default, a level which
differs from the database, `auto`, an unknown level, a level of a plugin, and the refusal of an
empty value and of `variable`. `Camunda7VersionOneDatabaseIT` (Spring Boot) starts the application
on a database which a plain engine set up like the starter of version 1, with a running workflow,
and on a new database. `Camunda7WorkflowLifecycleTest#theEngineHasTheHistoryLevelAndIdsOfSpringBoot`
and `Camunda7HistoryLevelTest` (Quarkus) hold the default and the key on Quarkus.

**Where it is cited.**

- javadoc of `Camunda7HistoryLevel`
- the comments next to `Camunda7HistoryLevel.applyTo` in `Camunda7EngineHolder` (Spring Boot)
  and `Camunda7QuarkusEngineHolder` (Quarkus)
- `README.md`, section "Embedded-engine wiring"
- `UPGRADE.md`, section "The engine keeps the history level and the ids of version 1"
- `client-configuration-inventory.yml`, entries `history`, `idGenerator`,
  `camunda.bpm.history-level` and `camunda.bpm.id-generator`
- wiki page `Configuration`
- the Operaton and CIB seven adapters get the same entry through the sync

**Addendum:** see decision 63.

### 59. The job executor fetches the jobs of this application's workflow modules, every version of them

Proposed by story 2106. Decided by the maintainer on 2026-11-09: the engine works deployment-aware, with no
key to switch it off.

**Why.** During a rolling update, nodes with the old and the new release share one database. The new release
deploys a new version of a process, say with a new service task. Without the setting, a node with the old
release fetches the jobs of that version as well. It has no method for the new task, so the job fails three
times at once and ends in an incident. With the setting, the job executor fetches only the jobs of deployments
registered with its engine. The old node never registered the new deployment, because it was made after the
node started.

The setting alone does harm, though. The deploy command registers only the deployment it makes, or the
duplicate it finds. A workflow started on an older version runs on an older deployment. After a restart nobody
fetches its timers and continuations, and it stops without an error and without an incident. Version 1 avoided
this because it ran as a process application, which registered the earlier deployments by name
(`resumePreviousVersionsBy(RESUME_BY_DEPLOYMENT_NAME)`). Version 2 does the same through the engine API.

**What holds.**

- Both platforms build the engine with `jobExecutorDeploymentAware=true`. The inventory lists the setting as
  `set-by-adapter`.
- After the deploy command of a workflow module, the adapter registers every deployment whose name is the
  module's id, in the tenant the module deploys into (`withoutTenantId()` where it deploys into none). This is
  one query per workflow module and start.
- The source of a deployment is not read. Version 1 wrote the application name there, and the adapter's own
  format may change. Every deployment under the module's name held the full set of the module's models at its
  time, so registering all of them is right.
- A version faded out with `outfaded-versions` stays registered. Workflows may still run on it, and the
  registration costs nothing.
- A deployment under another name, or in another tenant, is not registered: another workflow module, another
  application, a modelling tool. A second application deploying a module of the same id cannot be told apart, as
  decision 17 says for the name check.
- Jobs without a deployment (history cleanup, batches) are fetched by every node, as the engine does it.

What is measured, against PostgreSQL with two nodes of one application on 2026-11-10: without the setting, an
old node fetched the jobs of the new task, and each failed three times within 133 ms and ended in an incident.
With the setting but without the registration, the timer of a workflow on version 1 was not fetched for 120
seconds after the restart, with no incident. With the registration it was fetched, also where VanillaBP 1.6.0
had made the deployment.

`Camunda7DeploymentAwareJobAcquisitionTest` holds the rules with two engines on one database.
`Camunda7OldProcessVersionsIT` and the Quarkus `Camunda7OldProcessVersionsTest` hold that both platforms set
the flag and register every version.

**Where it is referred to.** `Camunda7JobExecutorRegistration` (type javadoc) and its call in
`Camunda7DeploymentService#deployResources`; the comment at `setJobExecutorDeploymentAware` in
`Camunda7EngineHolder` (Spring Boot) and `Camunda7QuarkusEngineHolder`; `client-configuration-inventory.yml`
(`jobExecutorDeploymentAware`, `camunda.bpm.job-execution.deployment-aware`); README section "The job executor
serves every version of a workflow module"; `UPGRADE.md` section "The job executor is always deployment-aware";
wiki page *Configuration*, section "Which jobs a node fetches, also during a rolling update".

### 60. A bean `camundaBpmDataSource` is the engine's datasource as in version 1, and the engine behaves by the datasource it really gets

Proposed by story 2113. Decided by the maintainer on 2026-11-09.

Camunda's Spring Boot starter of version 1 took a `DataSource` bean of the name or qualifier
`camundaBpmDataSource` instead of the application's datasource. It took a
`PlatformTransactionManager` of the name or qualifier `camundaBpmTransactionManager` the same way.
The two were chosen apart from each other. Version 2 does the same where an adapter id names no
datasource (`data-source-name` unset or `default`). Without that, a version 1 application with an
engine database of its own would run on its application database. With `database-schema-update`
at its default the engine creates empty tables there. The running workflows seem to be gone, and
nothing says so. A `data-source-name` with any other value wins over the bean.

Three things differ from version 1, all on purpose:

- With several datasources, `camundaBpmDataSource` is the choice, and the start does not end with
  "name the datasource". The bean already names it.
- A `camundaBpmDataSource` which is not the application's default datasource gets a transaction
  manager of the adapter's own, unless there is a `camundaBpmTransactionManager`. Version 1 used the
  application's transaction manager there. That manager does not manage the engine's datasource. So
  the statements of one engine command were committed one by one, or not at all, depending on the
  pool. This was measured from the sources of `camunda-bpm-spring-boot-starter` 7.24.0,
  `DefaultDatasourceConfiguration#preInit`, not tried in an application.
- Two beans with the qualifier end the start, as Spring's `@Qualifier` did in version 1.

What the engine does then follows the datasource it really runs on, not the key. A
`camundaBpmDataSource` which is not the application's default datasource is a datasource of its
own: the engine does not join the caller's transaction, deliveries are deduplicated (decision 6),
and the start uses two phases. The application's default datasource is the one Spring injects by
type, so a `@Primary` bean or the only one. An application whose only datasource is called
`camundaBpmDataSource` shares it with the engine, as before.

**Addendum of story 2116, decided by the maintainer on 2026-11-10.** The check that two adapter
ids do not share a database (decision 47) follows the datasource too. It compares the bean name of
the datasource each engine got, and the application's default datasource counts as one datasource
however it was reached. Before, the check read only the keys. So it missed an id without
`data-source-name`, which runs on `camundaBpmDataSource`, next to an id with
`data-source-name: camundaBpmDataSource`. It also missed an id on the default datasource next to an
id which names that datasource by its bean name, such as `dataSource`. An alias and the bean name
compare equal as well. The table prefix is still read from the key. A fork adapter which builds its
identity from the keys describes the default datasource the same way, so the check across adapter
types still works. Quarkus is not touched, because it names its datasources in the configuration.

Quarkus has nothing like it. Version 1 had no Quarkus adapter, and Quarkus names its datasources in
the configuration, not as beans.

**Where it is cited.**

- `spring-boot/src/main/java/io/vanillabp/camunda7/springboot/engine/Camunda7EngineDatabase.java`
  (type Javadoc and `choose`)
- `spring-boot/src/main/java/io/vanillabp/camunda7/springboot/engine/Camunda7EngineHolder.java`
  (class Javadoc, field `ownDataSource`, field `instanceIdentity`, method `nameOfTheDataSource`)
- `spring-boot/src/main/java/io/vanillabp/camunda7/springboot/Camunda7AdapterBeanRegistrar.java`
  (method `instanceIdentities`)
- `core/src/main/java/io/vanillabp/camunda7/engine/Camunda7InstanceIdentity.java` (parameter
  `dataSourceName`)
- `spring-boot/src/test/java/io/vanillabp/camunda7/springboot/it/Camunda7VersionOneDataSourceTest.java`
- `README.md`, section "Embedded-engine wiring", and the section on several ids of one type
- `UPGRADE.md`, section "A `camundaBpmDataSource` works as before, and a `camunda.bpm.*` key ends the boot"
- wiki page *Configuration*, section "Choosing the datasource"
- wiki page *Configuration*, section "Several engines side by side"

**Addendum:** see decision 62 and decision 64.

### 61. An engine plugin which changes a setting the adapter sets ends the start, unless a key allows it

Proposed by story 2119. Decided by the maintainer on 2026-11-10: the start ends while the key is not set.
With the key set, each changed setting gets a WARN.

**Why.** The engine runs the `ProcessEnginePlugin`s of the application after the adapter set up the engine
configuration. So a plugin could change any setting the adapter sets itself, and nobody would notice. Think of
`jobExecutorDeploymentAware=false` (decision 59), another id generator (decision 58) or another class loader.
The application would lose what the adapter promises, and the first sign would be a stuck workflow during a
rolling update. Plugins stay supported, though. A data format (SPIN, camunda-xstream) needs one, and an
application reaches every setting without a key through one.

**What holds.**

- The adapter puts a small plugin of its own before, between and after the plugins of the application. Each
  one compares the watched settings with what the one before it saw. So a change is reported with the class of
  the plugin which made it. A plugin configured under `engine-plugins` and a plugin bean are watched alike.
- This happens in each of the three steps of a plugin: `preInit`, `postInit` and `postProcessEngineBuild`.
  The engine fills some settings itself between two steps, so each step starts from what the engine holds
  when the step begins. A change found in `postProcessEngineBuild` closes the engine again before the start
  ends.
- The watched settings are the engine settings which `client-configuration-inventory.yml` marks as
  `set-by-adapter`: `applicationContext` (Spring Boot only), `classLoader`, `processEngineName`,
  `transactionManager`, `transactionsExternallyManaged`, `customPreBPMNParseListeners`,
  `customPostBPMNParseListeners`, `customEventHandlers`, `customJobHandlers`, `expressionManager`,
  `historyEventHandler`,
  `customPostCommandInterceptorsTxRequired`, `customPostCommandInterceptorsTxRequiresNew`, `jobExecutor`,
  `jobExecutorActivate`, `idGenerator` and `jobExecutorDeploymentAware`. Every other setting stays free for a
  plugin.
- A list is changed only if an entry the adapter put there is gone. Adding a parse listener or a command
  interceptor is what many plugins do, and it is fine. An entry counts as there only if it is the same object.
- The message which ends the start names each setting, the adapter's value, the plugin and the step, and the
  key `vanillabp.adapters.<adapter-id>.allow-plugins-to-change-adapter-settings`. With that key set to
  `true`, the start goes on, and each change gets one WARN with the same facts. Only the adapter level exists,
  because the settings belong to the engine, and one engine serves every workflow module of the adapter id.
- On Quarkus a plugin bean was removed by ArC before, because nothing injects it, and the engine was built
  without it. The extension now keeps every `ProcessEnginePlugin` bean, as it keeps the engine customizers.
- An engine customizer (`Camunda7EngineCustomizer`) is not watched. It runs before the plugins, and what it
  sets is part of what the plugins are compared against.

**The history level is not watched.** It has its own key (`history-level`, decision 58), so it is a setting the
application owns, not one the adapter sets on its own. Decision 58 also lets a plugin add a history level and
lets its value win. And a level which differs from the database ends the start anyway, with the adapter's
message. The same holds for every other setting the inventory lists as `supported`.

**What changes for decision 58.** Its sentence "An engine plugin or an engine customizer still runs after the
adapter, so its values win" now holds for a plugin only together with the new key, as far as the id generator is
concerned. An application which wants the `DbIdGenerator` sets it with a plugin and sets the key. Decision 58
has an addendum which says so.

**Tests.** `Camunda7AdapterSettingsGuardTest` (core, real engine on H2) holds the rules: a changed setting, the
key, a free setting, an added and a removed list entry, a change in `postInit` and one after the build.
`Camunda7PluginChangingAnAdapterSettingIT` holds them on a booted Spring Boot application.
`Camunda7PluginChangingAnAdapterSettingTest` (a CDI bean) and
`Camunda7PluginAllowedToChangeAnAdapterSettingTest` (two plugins under `engine-plugins`) hold them on Quarkus.

**Where it is cited.**

- type javadoc of `core/src/main/java/io/vanillabp/camunda7/engine/Camunda7AdapterSettingsGuard.java`
- `client-configuration-inventory.yml`, the comment above the `set-by-adapter` settings of the engine surface,
  and the entries `idGenerator` and `jobExecutorDeploymentAware`
- `README.md`, section "Embedded-engine wiring"
- `UPGRADE.md`, section "Camunda's Spring Boot starter no longer builds the engine"
- wiki page *Configuration*, the key table and the section "A plugin may not change what the adapter sets"
- the Operaton and CIB seven adapters get the same entry through the sync

**Addendum:** see decision 63 and decision 71.

### 62. A `data-source-name` which names the application's default datasource is no datasource of its own

Proposed by story 2123. The story asked: treat such a name like `default`, or only warn? Its
default answer was "treat it like `default`, with an INFO line at the start". This is that default.
The maintainer has not decided it yet and can still overrule it.

This is an addendum to decision 60 (and to its addendum of story 2116).

**Why.** Before, any value of `data-source-name` other than `default` made the engine run on "a
datasource of its own": a transaction manager of the adapter's own, no joining of the caller's
transaction, and deduplicated deliveries. That was also true for `data-source-name: dataSource`,
which is the bean name of Spring Boot's default datasource. The engine then ran on the very same
datasource as the business data, but committed apart from them. Nothing needed that, and it cost a
store access per task. Since story 2116 the check for two engines on one database already treats
the default datasource as one datasource, however it is reached. The engine's behaviour now
follows the same rule.

**What holds.**

- On Spring Boot, a `data-source-name` whose bean is the application's default datasource (the one
  Spring injects by type: a `@Primary` bean, or the only one which is a default candidate) is
  treated like `default`. The engine uses the application's transaction manager, joins the caller's
  transaction, and does not deduplicate deliveries. An INFO line at the start says so.
- A bean `camundaBpmTransactionManager` is not looked at in this case. The key names a datasource
  on purpose, and version 1 had no such key.
- An application whose only datasource is the named bean shares it, as decision 60 already says
  for an only datasource called `camundaBpmDataSource`.
- Every other named datasource stays a datasource of its own, as before.
- On Quarkus, the value `<default>`, which is Quarkus' own name of the default datasource, is read
  as `default`. This holds for the engine and for the check for two engines on one database.

**Tests.** `Camunda7DefaultDataSourceByItsNameTest` (Spring Boot) compares `default` and
`dataSource` (datasource, transaction manager, own-datasource flag of the engine and of the task
registry, deduplication), the primary one of several datasources, and a datasource which is not
the default one. `Camunda7DefaultDataSourceByItsNameTest` (Quarkus deployment) holds `<default>`.
`Camunda7EngineHolderTest#jobExecutorLifecycleIsReferenceCounted` got a second datasource, so its
named datasource is still one of its own.

**Where it is referred to:**

- `spring-boot/src/main/java/io/vanillabp/camunda7/springboot/engine/Camunda7EngineHolder.java`:
  class javadoc (datasource bullet), `afterPropertiesSet`, `isTheApplicationsDefaultDataSource`
- `spring-boot/src/main/java/io/vanillabp/camunda7/springboot/Camunda7AdapterBeanRegistrar.java`:
  the engine holder is always given the application's datasource and transaction manager suppliers
- `quarkus/runtime/src/main/java/io/vanillabp/camunda7/quarkus/runtime/Camunda7EngineProducer.java`:
  `dataSourceNameOf`; `Camunda7AdapterProducer#instanceIdentityOf`;
  `VanillaBpCamunda7Properties.Camunda7AdapterKeys#dataSourceName`
- `README.md`, section "Embedded-engine wiring" and the paragraph on `joinsTheApplicationTransaction()`
- wiki page *Configuration*, section "Choosing the datasource"
- decision 60, which points here
- the Operaton and CIB seven adapters get the same entry through the sync

### 63. The id generator has a key, `id-generator`, and is no longer watched as an adapter setting

Proposed by story 2124. The story asked: correct the advice (a plugin sets the generator's command
executor in `postInit`), or add a key `vanillabp.adapters.<id>.id-generator` with `uuid` (default)
and `db`? Its default answer was the key, because the advice would ask for engine API in
application code. This is that default. The maintainer has not decided it yet and can still
overrule it.

This is an addendum to decision 58 and to decision 61.

**Why.** Decision 58, `UPGRADE.md` and the wiki said: an application which wants the
`DbIdGenerator` sets it with an engine plugin (since decision 61 together with
`allow-plugins-to-change-adapter-settings`). That does not work. A `DbIdGenerator` which a plugin
sets in `preInit` has no command executor, and the first deployment fails with a
`NullPointerException`. The engine wires the generator itself only where no generator is set when
it is built. Decision 50 already says why application code should not touch the engine for such a
setting.

**What holds.**

- The key `vanillabp.adapters.<adapter-id>.id-generator` takes `uuid` (the default) or `db`. Case
  and blanks around the value do not matter. Anything else, the empty value included, ends the start
  with the two allowed values. Only the adapter level exists, because the setting belongs to the
  engine, as the history level does.
- `uuid` sets the `StrongUuidGenerator`, as before (decision 58).
- `db` leaves the setting empty, so the engine builds its `DbIdGenerator` with its command executor.
  An INFO line at the start says so.
- Quarkus gets the same key.
- The id generator is no longer one of the settings the plugin watch of decision 61 looks at. It
  has a key now, so it belongs to the application, like the history level. A plugin may still
  replace it, without the key `allow-plugins-to-change-adapter-settings`.
- `client-configuration-inventory.yml` lists `idGenerator` and `camunda.bpm.id-generator` as
  `supported` with the new key. A left-over `camunda.bpm.id-generator` still ends the start, and
  the message now names the new key (`uuid` for the starter's `strong`, `db` for `simple`).

**What changes in the log.** Decision 58: "An application which wants the `DbIdGenerator` sets it
with an engine plugin" and its addendum of story 2119 are replaced by the key. Decision 61: the list
of watched settings loses `idGenerator`, and the paragraph "What changes for decision 58" is
superseded. Both entries point here.

**Tests.** `Camunda7IdGeneratorTest` (core, real engine on H2): the default makes UUIDs for a
deployment, a process instance and a task; `db` makes numbers for all three; an unknown value is
explained. `Camunda7IdGeneratorKeyTest` (Spring Boot) and `Camunda7IdGeneratorTest` (Quarkus
deployment) hold the key on a booted application. `Camunda7AdapterSettingsGuardTest` now uses
`jobExecutorDeploymentAware` as its watched example and holds that a plugin may replace the id
generator. `Camunda7PluginAllowedToChangeAnAdapterSettingTest` (Quarkus) the same on Quarkus.
`Camunda7VersionOneKeysTest` holds the new hint for `camunda.bpm.id-generator`.

**Where it is referred to:**

- `core/src/main/java/io/vanillabp/camunda7/engine/Camunda7IdGenerator.java` (type javadoc, cites
  decision 58)
- `core/src/main/java/io/vanillabp/camunda7/engine/Camunda7AdapterSettingsGuard.java` (type javadoc
  and the list of watched settings)
- `core/src/main/java/io/vanillabp/camunda7/engine/Camunda7EngineProperties.java` (`id-generator`)
- `Camunda7EngineHolder` (Spring Boot) and `Camunda7QuarkusEngineHolder` (Quarkus), next to
  `Camunda7HistoryLevel.applyTo`
- `quarkus/runtime/.../VanillaBpCamunda7Properties.java` (`idGenerator()`)
- `spring-boot/src/main/resources/META-INF/additional-spring-configuration-metadata.json`
- `spring-boot/src/main/java/io/vanillabp/camunda7/springboot/Camunda7VersionOneKeys.java`
  (rule `id-generator`)
- `client-configuration-inventory.yml` (entries `idGenerator`, `camunda.bpm.id-generator`)
- `README.md`, the key list and section "Embedded-engine wiring"
- `UPGRADE.md`, section "The engine keeps the history level and the ids of version 1"
- wiki page *Configuration* (key table, the section on history level and ids, the section on plugins)
- the Operaton and CIB seven adapters get the same entry through the sync

### 64. A key of a fork's renamed starter ends the start like a key of version 1

Proposed by story 2137. The story asked: should the Operaton and CIB seven adapters also check
their own starter keys (`operaton.bpm.*`, or CIB seven's prefix), with the same hints? Its default
answer was "yes, with a test; the keys of the web applications excepted". This is that default. The
maintainer has not decided it yet and can still overrule it.

The story proposed a fork-own rule. It is a generic rule of this adapter instead, with one name set
by a fork's sync recipe, because the check itself is the same for every engine of the Camunda 7
family.

**Why.** No version 2 adapter of the Camunda 7 family uses a Spring Boot starter to build its
engine. So a key of the engine's own starter changes nothing, and nothing says so. That breaks the
rule that a key nobody reads ends the start. For Camunda 7 and CIB seven the starter's keys are the
keys of version 1, `camunda.bpm.*`, which are checked since story 2113 (CIB seven kept Camunda's
prefix, its starter reads `camunda.bpm.*`). Operaton renamed them to `operaton.bpm.*`, and those
were not checked.

**What holds.**

- `Camunda7VersionOneKeys.ENGINE_STARTER_NAME` names the engine in the keys of its starter,
  `<name>.bpm.*`. It is `camunda` here. A fork whose starter reads keys of another name has its sync
  recipe write that name: Operaton's recipe `rewrite/vanillabp-operaton.yml` writes `operaton`. CIB
  seven needs nothing.
- Where the name differs from `camunda`, both prefixes are checked, with the same rules and hints,
  in the property form and as environment variables (`OPERATON_BPM_*`). The message has one more
  line which says that the keys below the engine's prefix belong to the engine's starter.
- The keys which the webapps module of the adapter reads (`webapp`, `enabled`) are left alone below
  the engine's prefix only, because the engine's web applications read that prefix. Below
  `camunda.bpm.` they end the start in such a fork, and the hint for `webapp` names the engine's key.
  This is what the Operaton fork had done on its own so far; after the sync its own change is no
  longer needed.
- The keys a starter writes itself (`version`, `is-enterprise`, `formatted-version`) are left alone
  below both prefixes.
- `client.*` below the engine's prefix is left alone where the external task client starter of the
  engine is on the classpath. Its class is taken to be Camunda's class in the engine's package,
  `org.<name>.bpm.client.spring.boot.starter.ClientProperties`. Checked by hand for Operaton 2.2.0 (`operaton-bpm-spring-boot-starter-external-task-client`); finding 2150 asks for a fork test. Below `camunda.bpm.` Camunda's
  client starter decides, as before.
- Quarkus is not touched: version 1 had no Quarkus adapter, and the forks' Quarkus extensions are not
  used either.

**Tests.** `Camunda7VersionOneKeysTest#theRenamedKeysOfAForkEndTheStart` and
`#theWebappsOfAForkReadTheRenamedKeysOnly` run the check with the name `operaton`.
`#anEngineWithTheKeysOfVersionOneHasOnePrefix` holds that the name `camunda` checks one prefix only.
The other cases of the class now name the starter `camunda` explicitly, so they hold in a fork
unchanged. In the Operaton adapter, `OperatonStarterKeysTest` (fork-own) fails without the recipe
rule.

**Where it is referred to:**

- `spring-boot/src/main/java/io/vanillabp/camunda7/springboot/Camunda7VersionOneKeys.java` (type
  javadoc, `ENGINE_STARTER_NAME`, `Prefix`, `endTheStartOnStarterKeys`, `isLeftAlone`,
  `successorOf`, `engineExternalTaskClientIsPresent`)
- `spring-boot/src/main/java/io/vanillabp/camunda7/springboot/Camunda7AdapterBeanRegistrar.java`
  (the call of the check)
- operaton-adapter: `rewrite/vanillabp-operaton.yml` (rule for `ENGINE_STARTER_NAME`), `README.md`,
  `OperatonStarterKeysTest`
- decision 60, which points here

### 65. Snapshots go to GitHub Packages as well, and the workflows can read them from there

Proposed by story 2158. It replaces the sentence of decision 56 which says that snapshots go from `main` to the snapshot repository of Maven Central with the profile `central-portal`. The rest of decision 56 holds. The snapshots of version 2 under the old groupId `org.camunda.community.vanillabp` still get nothing new.

**What was decided.** Every push to `main` publishes the snapshots of this repository to two places in one build: to
the snapshot repository of Maven Central, as before, and to GitHub Packages of this repository.
The profile `publish-snapshots` of the root POM does both. It publishes only where the Actions
variable `VANILLABP_PUBLISH` is `true`; the vanillabp organization sets it, a fork does not have it.
The profile `central-portal` of the parent is still what a release uses.

The workflows read the snapshots of the other VanillaBP repositories from GitHub Packages once the
organization sets the Actions variable `VANILLABP_SNAPSHOTS_FROM` to `github-packages`, and from the
snapshot repository of Maven Central while it is not set. `.github/maven/settings.xml` holds the
switch, a filter per repository by groupId, and the servers. Reading uses the `GITHUB_TOKEN` of
the run with `packages: read`; nobody has to create a token.

On your own machine nothing changes. `io.vanillabp:release-parent` still names the snapshot
repository of Maven Central, it still gets every snapshot, and reading it still needs no login.

**Why.** Maven Central answers the shared GitHub runners with HTTP 429 and a pause of about half an hour.
A build which asks Central for every VanillaBP snapshot stops there several times a week. GitHub
Packages has no such limit documented, and downloads with the `GITHUB_TOKEN` cost nothing. Maven
Central keeps the snapshots for everybody without a GitHub token. The switch is an organization
variable, so the builds go back to Maven Central without a push should GitHub Packages fail.

**Where it is referred to:** the addendum line of decision 56. `CONTRIBUTING.md` describes the
same, and `.github/maven/settings.xml` and the workflows say it in their comments.

**Addendum:** see decision 66.

### 66. Addendum to decision 65: a snapshot reaches Maven Central again, without a sources jar, and a refused request is repeated

Proposed by stories 2162 and 2160, 2026-11-13. It adds to decision 65, which brought the profile
`publish-snapshots`. The rest of decision 65 holds. `adapter-platform-integration` made the same
change, see decision 139 in adapter-platform-integration for the URL and decision 140 in
adapter-platform-integration for the sources jar and the repeats.

**The snapshot reaches Maven Central again.** The profile `publish-snapshots` sets the snapshot
repository of the POM to GitHub Packages, because that is where `maven-deploy-plugin` uploads.
`central-publishing-maven-plugin` 0.12.0 reads the same setting: where its configuration names no
`centralSnapshotsUrl`, it uploads a snapshot to the snapshot repository of the POM. So since story
2158 every snapshot of this repository went to GitHub Packages twice and never to Maven Central, and
the build stayed green. The configuration of the plugin in the profile now names
`https://central.sonatype.com/repository/maven-snapshots/` as `centralSnapshotsUrl`. The modules
which are not published keep `skip.central.release`, so the list of published modules is the same as
before.

**A snapshot carries no sources jar.** Maven Central answers the GitHub runners with 429 Too Many
Requests, and every file a publish uploads is one more request. The root POM no longer binds
`maven-source-plugin`, so a snapshot carries the jar, the POM and their checksums, and nothing else.
GitHub Packages gets no sources jar either, because both repositories get their files from one
build. A release still carries a sources jar and a javadoc jar: the release workflow runs with the
profile `release` of `io.vanillabp:release-parent`, which binds both. A developer who opens a class
of a snapshot in the IDE sees decompiled code again, as before the root POM bound the plugin.
Modules which build no jar and publish nothing (`integration-tests` and
`test-coverage-report/coverage-gate`) bind the plugin themselves. Without a file of its own in a
module, `central-publishing-maven-plugin` stops the whole publish, also for a module it leaves out,
and the sources jar is the one file such a module has.

**A refused request is repeated.** `.mvn/maven.config` tells Maven to repeat a request which a
server answers with 429 or 503. It repeats a request at most twice and waits as long as the
`Retry-After` header asks, up to 35 minutes. Central blocks a runner for about half an hour, and
every request during the block makes it longer, so waiting once is better than asking again. Maven
also uploads one file after the other instead of five at once. The file applies to every build of
this repository, on a laptop and in a pull request as well.

**Where it is referred to:** the addendum line of decision 65, the comments at `centralSnapshotsUrl`
and `skipPublishing` in the profile `publish-snapshots` of `pom.xml`, the comment in `pom.xml` where
`maven-source-plugin` used to be bound, the comment at `maven-source-plugin` in the POM of each
module which builds no jar, and the comments in `.mvn/maven.config`. None of them cites a number.

### 67. A switch set at task level ends the start

Decided by the maintainer on 2026-11-14: a key nobody reads ends the start, always.

This changes one passage of decision 20.

- Decision 20, the paragraph which starts "The key is `vanillabp.adapters.<id>.allow-listeners`",
  says "A value written there anyway gets one guiding warning which names the three levels that
  work, and the boot goes on." It now reads "A value written there anyway ends the start, with a
  message which names the key and the three levels that work."

The rest of the decision stays as it is.

#### What was wrong

`allow-listeners` is read at adapter, workflow-module and workflow level, but not at task level. A
value set at task level changed nothing, and the start only wrote one WARN about it and went on. So
the application ran with a value it did not ask for, and a WARN in a long start log is easy to
miss.

#### The decision

A value of `allow-listeners` at task level ends the start, on both platforms. The message names
each such key as it was written, the three levels where the key works, and why there is no task
level for it. It tells the reader to move the value to one of the three levels, or to remove it.

Both platforms bind the key at task level, because the task level shares its keys with the other
levels. So the adapter sees it on both platforms, and it is the adapter which ends the start, while
it builds the deployment service. On Quarkus this needs no build step: Quarkus does not end the
start on this key by itself. And the check at runtime also sees a key which an environment variable
or another configuration source of the running application brings.

The Camunda 8 adapter does the same for `allow-listeners` and `allow-connectors`, with the same
wording.

#### Where it is referred to

- Decision 20 in `DECISIONS.md` (see above).
- `Camunda7Listeners#refuseKeysSetAtTaskLevel` in `core`.
- `Camunda7AllowListenersResolver` in `core`, its class comment ("Why there is no task level").
- `Camunda7EngineProperties` in `core`, the field comment of `allowListeners`.
- `Camunda7AdapterBeanRegistrar` in `spring-boot`, where it builds the deployment service.
- `Camunda7AdapterProducer` in `quarkus/runtime`, where it builds the deployment services.
- `VanillaBpCamunda7Properties` in `spring-boot` and in `quarkus/runtime`,
  `allowListenersKeysAtTaskLevel` and the comment of `allowListeners`.
- `spring-boot/src/main/resources/META-INF/additional-spring-configuration-metadata.json`, the
  description of `allow-listeners`.
- `README.md`, the section "Listeners somebody modelled" ("There is no TASK level").
- The wiki page about listeners somebody modelled.
- The tests `Camunda7ListenersTest` (core), `Camunda7SwitchAtTaskLevelEndsTheStartTest`
  (spring-boot and quarkus/deployment) and `Camunda7AllowListenersOverlayTest`
  (quarkus/deployment).

### 68. A serialization format set at task level ends the start

Decided by the maintainer on 2026-11-17: `serialization-format` is not a value of a single task. It
goes down to the workflow and no further. A key nobody reads ends the start, always.

This adds one sentence to decision 9.

- Decision 9 says "So `serialization-format` is resolved per workflow, workflow module and adapter."
  Add after it: "There is no task level. A value set there ends the start (decision 68)."

The rest of the decision stays as it is.

#### What was wrong

The task level shares its keys with the workflow level. So both platforms bound
`serialization-format` at task level too, but nothing read it there. A value set at task level
changed nothing, and the start did not say so. The variables of that task were written in the
format of the workflow, the workflow module or the adapter, not in the one the line asked for.
Decision 67 had fixed the same gap for `allow-listeners`, and only for that key.

#### The decision

A value of `serialization-format` at task level ends the start, on both platforms. The message is
built like the one of decision 67: it names each such key as it was written, the three levels where
the key works, and why there is no task level for it. It tells the reader to move the value to one
of the three levels, or to remove it.

Why there is no task level: all tasks of a workflow read and write the same variables. A value one
task writes in one format is read by the next task, by an expression in the model and by Cockpit.
So one workflow needs one format.

As in decision 67, the adapter ends the start while it builds the deployment service, and Quarkus
needs no build step, because Quarkus does not end the start on this key by itself.

After this, every key of this adapter which the task level binds is either read there or ends the
start: `serialization-format` and `allow-listeners` are the only ones, and both end the start.

#### Where it is referred to

- Decision 9 in `DECISIONS.md` (see above).
- `Camunda7SerializationFormats` in `core`: its class comment, `SERIALIZATION_FORMAT_KEY` and
  `refuseKeysSetAtTaskLevel`.
- `Camunda7EngineProperties` in `core`, the field comment of `serializationFormat`.
- `Camunda7AdapterBeanRegistrar` in `spring-boot`, where it builds the deployment service.
- `Camunda7AdapterProducer` in `quarkus/runtime`, where it builds the deployment services.
- `VanillaBpCamunda7Properties` in `spring-boot` and in `quarkus/runtime`:
  `serializationFormatKeysAtTaskLevel`, `keysAtTaskLevel`, the comments of the task section and of
  `serializationFormat`.
- `spring-boot/src/main/resources/META-INF/additional-spring-configuration-metadata.json`, the
  description of `serialization-format`.
- `README.md`, the section about the variables a shared value becomes ("There is no task level").
- `UPGRADE.md`, the section "A shared value Camunda 7 has no variable type for needs a
  serialization format".
- The wiki page `Configuration`, the paragraph after the table of adapter keys.
- The tests `Camunda7SerializationFormatsTest` (core), `Camunda7SwitchAtTaskLevelEndsTheStartTest`
  (spring-boot) and `Camunda7SerializationFormatAtTaskLevelEndsTheStartTest` (quarkus/deployment).

### 69. The emergency exit for suspended definitions is bound, and written as configuration it ends the start

Built for platform story 2185 on 2026-11-21.

This changes one sentence of decision 48 and adds one paragraph to decision 12.

- Decision 48 says "`vanillabp.ignore-suspended-process-definitions` has no entry. It is a system
  property or an environment variable, not a key of `application.yaml`." Replace it with: "The
  configuration processor writes an entry for `vanillabp.ignore-suspended-process-definitions`,
  because the overlay binds it (decision 69). Its description says that it is a system property or
  an environment variable, and not a key of `application.yaml`."
- Decision 12: add the paragraph "How the platforms see the key" below after the paragraph which
  starts with "It is a system property and not a configuration key."

The rest of both decisions stays as it is.

#### What was wrong

Since platform story 2185, Spring Boot ends the start for a key below `vanillabp` which no
`@ConfigurationProperties` class binds. A system property and an environment variable are property
sources as well. The adapter read the switch with `System.getProperty` and `System.getenv`, so
nothing bound it. An operator who set the switch in an emergency got a start which ended with
"Nothing reads this key below 'vanillabp'". That is the one situation the switch exists for.

#### How the platforms see the key

On Spring Boot the adapter's overlay `VanillaBpCamunda7Properties` binds
`ignore-suspended-process-definitions` at the root of the tree, as a string. That is all the field
does. `SuspendedProcessDefinitions` still reads the system property and the environment variable
itself and decides what the switch does. The field is a string, so a value which is not `true`
still gets the warning of decision 12 and not a conversion error.

Bound, a value in `application.yaml` would be taken over and still change nothing. So the adapter
ends the start when the key is written in any property source except the system properties and the
environment variables. The message names where it is written and the two ways to set it. A command
line argument `--vanillabp.ignore-suspended-process-definitions=true` is such a source too. It ends
the start for the same reason, and the message says to use `-D` instead.

Quarkus needs nothing. SmallRye does not report a system property or an environment variable which
no mapping knows, and a test shows that a start with the system property goes on and logs the
warning. A value in `application.yaml` or `application.properties` is an unknown key there, and
Quarkus ends the start with its own message.

The key stays at the root and has no adapter part, as decision 12 says.

**Addendum:** decision 74 replaces the paragraph which starts with "Quarkus needs nothing". Quarkus
does report a system property below `vanillabp` which no mapping knows. The overlay maps the key
there too, and a value in `application.yaml` ends the start with the adapter's message.

#### Where it is referred to

- Decisions 12 and 48 in `DECISIONS.md` (see above).
- `SuspendedProcessDefinitions` in `core`: `refuseTheSwitchSetAsConfiguration`.
- `VanillaBpCamunda7Properties` in `spring-boot`: the field `ignoreSuspendedProcessDefinitions`.
- `Camunda7AdapterBeanRegistrar` in `spring-boot`: `whereTheSwitchIsSetAsConfiguration`.
- `README.md`, the section "A suspended version counts, and how to get past it once".
- The tests `EmergencyExitForSuspendedDefinitionsTest` (spring-boot),
  `Camunda7EmergencyExitAsSystemPropertyTest` (quarkus/deployment) and
  `Camunda7OldProcessVersionsIT#theEmergencyExitTakesTheSuspendedVersionOut` (integration-tests).

### 70. The line about starts of the BPMS names the start events the engine fires by itself, and a message start event is none of them

Decided by the maintainer on 2026-11-22, as the default answer of story 2189.

#### What was wrong

While it wires a process, the adapter writes one INFO line, "BPMN process '...' is started by the
BPMS itself", followed by its start events. Since story 2187 the plain start event is left out of
that line. A message start event was still named. So a process which the application starts by a
message said in the log that the engine starts it on its own. The comment of the method said
timer, signal and condition, and the code did not match it.

#### The decision

The line names only the start events the engine fires by itself: a timer, a signal and a
condition. A process without any of them gets no such line.

A message start event is left out for the same reason as the plain one. The engine does not fire
it by itself. The application calls `startWorkflowByMessage` of its process service and brings
the aggregate along. That is also why a process with only plain or message start events needs no
`@WorkflowStartedByBpms` method. So the line now names the same start events which make the core
ask for that method, and the reader of the log sees the same rule twice.

The core still gets every start event, with its kind. Only the log line changes.

A message which somebody correlates past VanillaBP, through the REST API for example, does start
the process without the application. That start is refused, as decision 28 says, and its message
names the method to write. The INFO line at the start is not the place to warn about it.

#### Where it is referred to

- `Camunda7DeploymentService` in `core`: `FIRED_BY_THE_ENGINE` and the comment in
  `wireBpmsInitiatedStarts`.
- `README.md`, the section about who starts a workflow ("Some processes have a start event which
  the engine fires by itself").
- The test `Camunda7StartsOfTheEngineReportTest` (core).

### 71. The job executor has keys of the adapter, and they work together with the due-date sleep

Decided by the maintainer on 2026-12-06, in the story "Give the job executor settings keys of the
adapter".

This is an addendum to decision 18 and to decision 61.

#### What was wrong

The adapter builds the job executor itself. It gave the thread pool a fixed size: 3 core threads,
10 at most, and a queue of 10 on Spring Boot or 3 on Quarkus. Version 1 had a queue of 3 on Spring
Boot as well, because Camunda's starter built the pool, and nothing said why the 10 came in. How the job executor fetches, locks
and orders jobs stayed at the engine's defaults. `client-configuration-inventory.yml` answered all
of this with `not-supported` or `set-by-adapter`. Its reason was that the adapter is built and
tested with the defaults of the engine. That reason is test effort, not a technical reason. And an
application could not size the pool at all: an engine plugin does not reach the Spring thread pool,
and a plugin which replaces the job executor ends the start (decision 61).

#### The decision

The settings of the job executor get keys below `vanillabp.adapters.<id>.job-executor`, on Spring
Boot and on Quarkus:

- the thread pool: `core-pool-size`, `max-pool-size`, `queue-capacity`;
- fetching and locking: `max-jobs-per-acquisition`, `lock-time`, `wait-time`, `max-wait`,
  `wait-increase-factor`, `backoff-time`, `max-backoff`, `backoff-decrease-threshold`;
- the order of jobs: `acquire-by-priority`, `prefer-timer-jobs`, `priority-range-min`,
  `priority-range-max`.

They are settings of the whole engine, so only the adapter level exists. They stay one block below
`job-executor` and do not become keys of their own next to the others: there are fifteen of them,
and a fork adds its own to the same block, such as Operaton's `acquire-with-skip-locked`.

The times `lock-time`, `wait-time`, `max-wait`, `backoff-time` and `max-backoff` are ISO-8601
durations such as `PT5M`, like every other duration of VanillaBP: `max-task-age` and `retention`
of the platform, `job-timeout` and `retry-backoff` of the Camunda 8 adapter, and
`history-time-to-live` here. The adapter binds them as text and parses them itself with
`Duration.parse`, on both platforms. A number without a unit ends the start, because Spring Boot
would read it as milliseconds and Quarkus as seconds, and nobody would see which. The message shows
the ISO form of the number read as milliseconds, which is what the keys of version 1 counted.
Spring Boot's simple form, such as `5s`, ends the start too, with its ISO form, so that one form
works on both platforms and the docs show only that one. The engine counts milliseconds in an `int`
(`lock-time`, `wait-time`, `backoff-time`) or a `long` (`max-wait`, `max-backoff`), so a duration
which does not fit, which has a part of a millisecond, or which is zero or negative where that does
not work, ends the start as well.

Every default is the engine's own, and the pool is the one Camunda's Spring Boot starter of
version 1 built: 3 core threads, 10 at most and a queue of 3. This is the default on both
platforms. On Quarkus the engine's `DefaultJobExecutor` built that pool already. On Spring Boot
the queue goes back from 10 to 3, so nothing changes for an application which comes from version 1.

The start warns when `max-pool-size` is larger than the most connections the engine's datasource
opens, read from HikariCP on Spring Boot and from Agroal on Quarkus. Each job holds one connection
of the engine's transaction while it runs, so a thread above the size of the connection pool waits
for a connection instead of working, and keeps the application's own requests waiting. That is
legal, so it is a warning and not the end of the start. A datasource which does not say its size
gets no warning, because a guess would be a wrong one.

The values are checked before the pool exists. All wrong values are named at once, each with what
to write: a number below 1 where at least one thread or job is needed, a negative backoff,
`max-pool-size` below `core-pool-size`, `max-wait` below `wait-time`, a `wait-increase-factor` of 1
or less, `priority-range-min` above `priority-range-max`, and two cases where the engine would
quietly do something else than the key says. A `backoff-time` with a smaller `max-backoff` means no
backoff at all, because the engine caps every backoff at `max-backoff`, whose default is 0. And a
priority range without `acquire-by-priority: true` is never read by the engine. A value of the
wrong type ends the start through the binding of Spring Boot or Quarkus, which names the key.

The keys of version 1, `camunda.bpm.job-execution.*` and
`camunda.bpm.job-executor-acquire-by-priority`, and the keys of the engine's Quarkus extension
below `quarkus.camunda.job-executor` still end the start. Their message now names the new key.

#### What stays `set-by-adapter`, and why

`jobExecutor`, `jobExecutorActivate` and `jobExecutorDeploymentAware` stay the adapter's:

- `jobExecutor`: the adapter builds the executor, because only a subclass can install the
  acquisition loop of the due-date sleep (decision 18), and because on Spring Boot it runs on a
  Spring thread pool. The keys reach everything a user sets on it.
- `jobExecutorActivate`: the executor starts when workflow processing starts, after the
  deployment, and not when the engine is built. A switch would start it before the adapter wired
  the models.
- `jobExecutorDeploymentAware`: decision 59.

`camunda.bpm.job-execution.keep-alive-seconds` gets no key. On Quarkus the engine's
`DefaultJobExecutor` builds its pool with a keep-alive of 0 and has no setter for it. A key which
works on one platform only would make the two platforms different adapters.

The keys are settings of the application, so the plugin watch of decision 61 does not look at
them. A plugin may change them without `allow-plugins-to-change-adapter-settings`, as decision 61
says for every `supported` setting. None of them was watched before: the watch compares the job
executor as an object, and the keys only change its fields.

#### How the keys meet the due-date sleep

The sleep of decision 18 sets `jobExecutorAcquireByDueDate` itself, and no key touches it. The
engine builds the order of the fetch query from three flags, in this order: priority, then timer
jobs first, then due date (`JobManager#findNextJobsToExecute`). The query returns only jobs which
are due, that is jobs without a due date or with a due date in the past. So each key was checked
against the sleep:

- `acquire-by-priority` and `prefer-timer-jobs` order only the jobs which must run now. Within
  one priority, or one kind of job, the due date still decides. The sleep still asks for the
  next due date of a job which is not due yet, and waits for it. So decision 18's sentence
  "acquiring in some other order picks the wrong job" does not hold for these orders. The
  application asked for them, and they never fetch a job which is not due.
  `Camunda7AcquireByPriorityWhileSleepingTest` holds both halves: with the sleep on and more jobs
  due than one cycle fetches, the job with the high priority runs first, and a high-priority timer
  which is not due yet does not run before its time.
- `priority-range-min` and `priority-range-max` limit which jobs this engine fetches at all. The
  due-date question of the sleep does not read the range. So a node whose range leaves out the
  next due job wakes for it, fetches nothing, and asks again. That costs one cycle per such due
  date, not a missed job.
- `max-jobs-per-acquisition` decides when a cycle is full. A cycle which got that many jobs from
  an engine is not idle, and the sleep never waits after it.
- `wait-time`, `max-wait` and `wait-increase-factor` decide the wait of an idle engine which
  polls. On a sleeping engine the next due date decides that wait instead. They still decide the
  wait after a due-date question which failed. `wait-increase-factor` is also the factor of the
  backoff.
- `backoff-time`, `max-backoff` and `backoff-decrease-threshold` work as without the sleep. A
  cycle which lost a job to another node's lock is not idle, so the engine's backoff decides.
- `lock-time` does not change the sleep. A job locked by a node which died is free again after
  the lock time. The due-date question does not look at locks, so a sleeping node fetches such a
  job at its next cycle, at the next due date or the next commit, and not when the lock ends.
  This was so before the key.
- The pool keys decide when the threads are full. A full pool is not idle either, as decision 18
  says.

#### Where it is referred to

- `core/src/main/java/io/vanillabp/camunda7/engine/Camunda7JobExecutorProperties.java` (type
  javadoc) and `Camunda7JobExecutorSettings.java` (type javadoc)
- `core/src/main/java/io/vanillabp/camunda7/engine/Camunda7JobExecutorSleep.java` (type javadoc)
- `Camunda7EngineHolder` (Spring Boot) and `Camunda7QuarkusEngineHolder` (Quarkus), where the
  keys are applied
- `Camunda7VersionOneKeys` (Spring Boot) and `Camunda7EngineExtensionKeys` (Quarkus)
- `client-configuration-inventory.yml`, the reason of `jobExecutor` and the new `supported`
  entries
- `README.md`, section "The job executor and its keys"
- `UPGRADE.md`, the sections on the keys of the starter and on the job executor
- wiki page *Configuration*, section "The job executor"
- the tests `Camunda7JobExecutorSettingsTest` and `Camunda7AcquireByPriorityWhileSleepingTest`
  (core), `Camunda7JobExecutorKeysTest` (Spring Boot and Quarkus), and on Quarkus
  `Camunda7JobExecutorTimeWithoutUnitTest`, `Camunda7JobExecutorPoolWarningTest` and
  `Camunda7QuarkusEngineHolderPoolSizeTest`
- the Operaton and CIB seven adapters get the same keys through the sync. Each of them keeps its
  own inventory and decision log.

### 72. A fork adds keys in files of its own, through `Camunda7AdditionalKeys`

Decided on 2026-12-06, in the story "Let a fork add job executor keys in files of its own". The
shape of the extension point is the story's default answer. The maintainer has not reviewed it
yet.

This is an addendum to decision 71.

#### What was wrong

The Operaton and CIB seven adapters take the code of this adapter by a nightly sync. A fork
changes code only where its engine differs. Every line it adds to a synced file comes back as a
merge conflict at the next sync which touches the same place. The keys of CIB seven 3.0 for
expression hardening showed it: their lines in the engine properties, the Quarkus mapping, the
producer and the Spring metadata conflicted with the job executor keys of decision 71. Operaton
2.2 has a setting this adapter does not know, `jobExecutorAcquireWithSkipLocked`. Decision 71
said it belongs into the block `job-executor`, but a fork could only add it by editing synced
files.

#### The decision

A fork adds a key in files which only its `main` has. The sync writes the branch `generated`
from a commit of this adapter and `main` merges it, so a file which `generated` never had stays
untouched. Three files are enough, all in `core`:

- a class which implements `Camunda7AdditionalKeys`. It names its keys below
  `vanillabp.adapters.<id>.`, each with a type (`Boolean`, `Integer`, `Long` or `String`). It
  may check the values beyond their type in `validate`, and it hands them to the engine in
  `applyTo`. The interface needs no Spring and no Quarkus.
- a line in `META-INF/services` which names the class. Both platforms find it with
  `ServiceLoader`.
- a `META-INF/spring-configuration-metadata.json` with the description of each key for the IDE.
  The configuration processor of the module `spring-boot` merges only one hand-written file,
  which is synced. Spring Boot's tools read the metadata of every jar, so the file in the jar of
  `core` is found as well. `EveryAdditionalKeyIsKnownToTheIdeTest` holds the keys against it.

A name may hold dots, so the same interface serves a key of the job executor
(`job-executor.acquire-with-skip-locked`) and a key at the adapter level. A name which the
adapter reads itself, or which two classes declare, ends the start.

Both platforms read each declared key as text and give it to `Camunda7AdditionalSettings`, which
parses it. So a wrong value gets the same message on both platforms. A boolean is only `true` or
`false`, in any case: Quarkus would also read `yes`, `on` or `y` as true, and Spring Boot does not
know `y`. An empty value counts as not set, because Quarkus cannot tell it from a missing one.
The problems of the values join the one message which ends the start because of the job executor
settings. Its headline names the job executor only where no additional key is wrong.
`applyTo` runs after the job executor keys of the adapter and before the engine plugins of the
application.

How the platforms count a declared key as read:

- On Spring Boot the platform writes down every key which a `@ConfigurationProperties` class
  took over, with a bind handler of a `ConfigurationPropertiesBindHandlerAdvisor`. A declared key
  has no such class, because its name is known only at runtime. So the engine holder binds each
  declared key by itself, with the bind handlers of every advisor of the application. Exactly the
  declared keys count as read, and a key next to them still ends the start.
- On Quarkus the adapter registers `Camunda7QuarkusAdditionalKeys` as a `ConfigBuilder`, for the
  configuration of static init and for the runtime configuration. Both check `vanillabp`, because
  the overlay `VanillaBpCamunda7Properties` is safe at static init. The builder tells SmallRye to
  leave `vanillabp.adapters.*.<name>` alone, for each declared name and nothing else. The engine producer reads the value with `Config`. The
  pattern holds for every adapter id, and the declared keys are part of `Camunda7ConfigurationKeys`,
  so the platform ends the start where one stands below the id of another adapter type.

A test which needs a fork's class writes the line in `META-INF/services` itself, with the file
name taken from the class. A file in the test resources would keep its name in the sync, while
the recipe renames the class it names. The new types carry `Camunda7` in their names, so the
type renames of both forks' recipes cover them without a new rule.

#### What the check for unknown keys does on Quarkus today

The check for unknown keys does not run on Quarkus in an application with this adapter, with or
without this decision. The deployment module has an empty BUILD_TIME mapping with the prefix
`vanillabp`. Where a BUILD_TIME mapping and a RUN_TIME mapping share a prefix, Quarkus tells the
runtime configuration to ignore every key below that prefix. Quarkus then only logs a warning
for a key nobody reads ("Unrecognized configuration key"), and the start goes on.

The mapping stays for now. Without it, 47 of the 55 Quarkus test classes of this adapter end
their start because of keys which are read but which SmallRye does not count: list elements such
as `declared-aggregate-values[0]` below a workflow, and the emergency exit
`vanillabp.ignore-suspended-process-definitions` as a system property. That is a story of its
own, together with the platform. Until then `Camunda7AdditionalKeysUnknownCheckTest` holds the
SmallRye part directly: with the builder exactly the declared keys pass, without it a declared
key is reported. With the mapping removed for a trial, a booted application reported a typo next
to the declared key and did not report the declared key itself.

**Addendum:** decision 74 replaces this section. The mapping is gone, and the check for unknown
keys runs on Quarkus.

#### What it does not cover yet

- A list value. The expression hardening of CIB seven has lists (`execution-allow-list`,
  `denied-expression-access`, `allowed-filter-expressions`). A list type needs a binding of
  `List<String>` on Spring Boot and a pattern for indexed keys on Quarkus.
- A setting which the plugin watch of decision 61 should guard. CIB seven adds its hardening
  settings to that watch. The interface would need a method which names such settings.

**Addendum:** decision 75 lets a declared key name the old keys it replaces, so their hint names
the fork's key. It also lets a fork register its class in `core` without a synced test failing.

#### Where it is referred to

- `core/src/main/java/io/vanillabp/camunda7/engine/Camunda7AdditionalKeys.java` (type javadoc)
- `Camunda7EngineHolder` (Spring Boot) and `Camunda7QuarkusEngineHolder` (Quarkus), where the
  keys are read, checked and applied
- `Camunda7IntegrationProcessor` and `Camunda7QuarkusAdditionalKeys` (Quarkus)
- `CONTRIBUTING.md`, section "Forks"
- the tests `Camunda7AdditionalSettingsTest` (core), `Camunda7AdditionalKeysTest` and
  `EveryAdditionalKeyIsKnownToTheIdeTest` (Spring Boot), and on Quarkus
  `Camunda7AdditionalKeysTest`, `Camunda7AdditionalKeyWrongValueTest`,
  `Camunda7AdditionalKeyOfAnotherAdapterTest` and `Camunda7AdditionalKeysUnknownCheckTest`

### 73. A version which a platform BOM manages gets no pin here, and each platform module takes its own BOM

Spring Boot and Quarkus each publish a BOM (bill of materials) with the versions of the libraries
they bring. That BOM answers a question nobody here should have to ask: does this version of a
library fit the Spring Boot or Quarkus version in use? The platform has already answered it.

**What a platform manages gets no version of ours.** A library which the Spring Boot BOM or the
Quarkus BOM manages, or which a Spring Boot starter or a Quarkus extension brings along, gets no
version property and no pin in this repository. Renovate raises the BOM, and the library moves with
it.

**Each platform has its own versions.** A Spring Boot module imports the Spring Boot BOM. A Quarkus
module imports the Quarkus BOM. No module imports both. Where both are imported, the first import
wins for every library the two have in common, and the other platform gets a version it was not
built for. This happened with H2: the Spring Boot BOM was imported first, so the Quarkus half got H2
2.4, but Quarkus 3.40.2 needs 2.5.

**A pin of our own is an exception, and its comment says why and when it goes.** There are three
reasons for such a pin. Neither BOM manages the library. A security fix is needed before the BOM has
it. Or a BOM brings a broken version. The comment stands right at the pin. It gives the reason and
says what has to happen before the pin can go, for example "until Spring Boot manages Nimbus" or
"until the Quarkus BOM has 2.5.252 or later". Whoever takes a framework update (Spring Boot,
Quarkus, the BOM of the BPMS) reads these comments, and removes in that same update every pin whose
condition is now met.

**When the two platforms want different versions.** Quarkus may already want a newer version of a
library while Spring Boot still wants the older one, or the other way round. An application runs on
one platform only, so at run time the BOM of its platform wins. The platform modules build and test
with the version of their own platform. A shared module holds code which both halves use (`core`
here). It sets no version of its own, compiles against the older of the two versions, and uses only
API which both versions have. The tests of each platform module prove that the shared code works
with the version of that platform. If the two APIs drift apart, the part which differs moves out of
the shared module into the two platform modules.

**A pin without such a comment is not one of the platform's.** It names a library which neither
BOM brings. It is still checked at every framework update, because a BOM may have taken the
library on since.

POMs written before this entry may still pin what a BOM manages. They are cleaned up in a change of
their own. A new pin follows this entry from now on.

### 74. On Quarkus, a key below `vanillabp` which nobody reads ends the start, and a key of this adapter below another type's id ends it on both platforms

Decided on 2026-12-06, in the story "End the Quarkus start on an unknown key below vanillabp". The
dependency on the platform snapshot was decided by the maintainer. The rest is the story's default
answer, and the maintainer has not reviewed it yet.

This replaces the section "What the check for unknown keys does on Quarkus today" of decision 72
and the paragraph of decision 69 which starts with "Quarkus needs nothing". The rest of both
decisions holds.

#### What was wrong

On Spring Boot a key below `vanillabp` which nobody reads ends the start. On Quarkus it only logged
"Unrecognized configuration key", and the start went on. The deployment module had an empty
BUILD_TIME mapping with the prefix `vanillabp`. Where a BUILD_TIME mapping and a RUN_TIME mapping
share a prefix, Quarkus puts the whole prefix on its ignore list. So a typo below `vanillabp` passed
in every application with this adapter.

The mapping could not simply go. The static-init configuration of Quarkus knows only the mappings a
bean injects, and this adapter injects its overlay. There the overlay was the only mapping of
`vanillabp`, and every key of the platform looked unknown. The platform solved that: since its
decision 155, the static-init configuration leaves keys below `vanillabp` alone, and the runtime
configuration checks them against every mapping. That change is in the platform's 2.0.1-SNAPSHOT,
so this adapter depends on that snapshot until the next patch release.

#### What changed

- The deployment module has no build-time mapping any more. A typo below `vanillabp` ends the start
  with the message of SmallRye, which names the key and the configuration source. This holds for an
  adapter section and for a workflow section, see `Camunda7TypoInTheAdapterSectionEndsTheStartTest`
  and `Camunda7TypoInAWorkflowSectionEndsTheStartTest`.
- The overlay `VanillaBpCamunda7Properties` of `quarkus/runtime` maps
  `ignore-suspended-process-definitions` at the root, as the Spring Boot overlay binds it. SmallRye
  reports a system property below `vanillabp` which no mapping knows, so without it the emergency
  exit of decision 12 would end the start. `SuspendedProcessDefinitions` still reads the system
  property and the environment variable itself. Mapped, a value in `application.yaml` would be
  taken over and change nothing. So the engine producer ends the start for it, with the message of
  Spring Boot. It looks at every configuration source except the system properties and the
  environment variables.
- The deployment module now has no class besides its build steps. Javadoc refuses to build the
  documentation of a module without a public class, and Maven Central wants the documentation of
  every jar. `maven.javadoc.skip` is for a module which publishes nothing, and this one is
  published. So `Camunda7IntegrationProcessor` is public, with a documented constructor. Quarkus
  does not care whether a processor is public.

#### Keys of this adapter below the id of another type

The platform ends the start for such a key since 2.1. This adapter names its keys in
`Camunda7ConfigurationKeys`. The check this adapter had before is gone.

#### Where it is referred to

- Decisions 69 and 72 in `DECISIONS.md` (see above).
- `Camunda7IntegrationProcessor` (`quarkus/deployment`), its type javadoc.
- `VanillaBpCamunda7Properties#ignoreSuspendedProcessDefinitions` (`quarkus/runtime`).
- `Camunda7ConfigurationKeys` (`core`).
- `README.md`, the section "A suspended version counts, and how to get past it once".
- The tests `EveryKeyIsNamedForThePlatformTest` (spring-boot and quarkus/deployment),
  `KeysBelowAnotherAdapterTypeTest` (spring-boot), and in `quarkus/deployment` `Camunda7TypoInTheAdapterSectionEndsTheStartTest`,
  `Camunda7TypoInAWorkflowSectionEndsTheStartTest`,
  `Camunda7KeysBelowAnotherAdapterTypeEndTheStartTest`,
  `Camunda7EmergencyExitAsSystemPropertyTest` and
  `Camunda7EmergencyExitAsConfigurationEndsTheStartTest`.

### 75. A fork's key names the keys it replaces, and their hint names the fork's key

Decided on 2026-12-06, in the story "Let a fork key name the keys it replaces". The shape is the
story's default answer. The maintainer has not reviewed it yet.

This is an addendum to decision 72. Everything of decision 72 holds.

#### What was wrong

A key of version 1 ends the start, and so does a key of the engine's own Quarkus extension. The
hint says what to write instead. For a key of the adapter it names the new key. Operaton's
`job-executor.acquire-with-skip-locked` is a key of the fork, added through
`Camunda7AdditionalKeys`. The old keys it replaces got the general hint all the same:
`operaton.bpm.job-executor-acquire-with-skip-locked` got "Nothing in VanillaBP 2 reads this key", and
`quarkus.operaton.generic-config.job-executor-acquire-with-skip-locked` got "Version 2 has no key for
this yet". The hints are static lists in `Camunda7VersionOneKeys` and `Camunda7EngineExtensionKeys`.
Both files are synced, so a fork could not add a hint without a merge conflict.

There was a second problem. `Camunda7AdditionalSettingsTest` asserted that the class path of `core`
names no implementation at all. A fork which registers its key in `core`, as decision 72 says, made
that synced test fail. Operaton put its line in `META-INF/services` into `spring-boot` and
`quarkus/runtime` instead.

#### The decision

A `Camunda7AdditionalKey` names the old keys it replaces, with `replacesStarterKey` and
`replacesExtensionKey`:

```java
Camunda7AdditionalKey
    .ofBoolean("job-executor.acquire-with-skip-locked")
    .replacesStarterKey("job-executor-acquire-with-skip-locked")
    .replacesExtensionKey("generic-config.job-executor-acquire-with-skip-locked")
```

An old key is written without its prefix: below `<name>.bpm.` for the Spring Boot starter, and below
`quarkus.<name>.` for the Quarkus extension. A key written with its prefix is refused at once. The
prefix is the adapter's business. On Spring Boot a replaced key is checked below every prefix the
adapter checks: `camunda.bpm.` of version 1, and the prefix of the engine's own starter where it has
another one, like `operaton.bpm.`. So a fork writes no prefix, and the sync recipes need no new rule.

`Camunda7AdditionalSettings.replacedStarterKeysOf` and `replacedExtensionKeysOf` hand the old keys
to the platforms. `Camunda7VersionOneKeys` (Spring Boot) and `Camunda7EngineExtensionKeys`
(Quarkus) add one rule per old key to their own rules. The hint is the one of the adapter's keys:
"Write 'vanillabp.adapters.<id>.<key>' instead." A rule of the adapter which covers a group, such as
`generic-config`, still covers the other keys of that group, because the more specific rule wins.
The core stays free of Spring Boot and Quarkus.

Three mistakes of a fork end the start:

- two keys replace the same old key. The old keys are compared without their dashes, because both
  platforms bind `acquire-by-priority` and `acquireByPriority` as one key. The message names both
  keys and both classes. `Camunda7AdditionalSettings` checks it, wherever it loads the
  implementations.
- a key replaces an old key which the adapter has a hint for already. Two hints for one key would
  compete. The platform check refuses it, because only the platform knows its rules.
- an old key is written with its prefix, or not in lower case with dashes.

A hint names only the new key. An old key of the adapter whose value counted milliseconds also says
how to write the value as an ISO-8601 duration. A key of a fork has no such addition. The fork knows
the unit, the adapter does not.

The last assertion of `Camunda7AdditionalSettingsTest.implementationsAreFoundThroughTheClassLoader`
now checks only the test's own implementation: the folder of the test names it, and the class
loader of `core` does not. A fork's own implementation may be on that class path.

#### Where it is referred to

- `Camunda7AdditionalKey` (type javadoc), `Camunda7AdditionalSettings`
- `Camunda7VersionOneKeys` and `Camunda7AdapterBeanRegistrar` (Spring Boot)
- `Camunda7EngineExtensionKeys`, `Camunda7EngineProducer` and `Camunda7QuarkusAdditionalKeys`
  (Quarkus)
- `CONTRIBUTING.md`, section "Forks"
- the tests `Camunda7AdditionalSettingsTest` (core), `Camunda7VersionOneKeysTest` and
  `Camunda7AdditionalKeysTest` (Spring Boot), and on Quarkus
  `Camunda7EngineExtensionKeysEdgeCasesTest`, `Camunda7ReplacedEngineExtensionKeysTest` and
  `Camunda7KeysReplacingTheSameKeyTest`

### 76. `history-time-to-live` takes an ISO-8601 duration of whole days only

Decided on 2026-12-07, in the story "Accept only ISO-8601 durations for keys which hold a time". The
maintainer set the rule: a value of the old form ends the start, and the message says exactly what
to write instead. The details are the story's default answers. The maintainer has not reviewed them
yet.

This is an addendum to decision 71. Everything of decision 71 holds.

#### What was wrong

Decision 71 says that `history-time-to-live` is an ISO-8601 duration like every other duration of
VanillaBP. The adapter did not check that. It handed the text to the engine as it was. The engine
reads a number without a unit as days, and of the ISO-8601 forms it reads only `P<n>D`. So `30`
worked and meant 30 days, while `PT48H` or `p30d` ended the start with an error of the engine which
named no key. The same `30` means milliseconds or seconds in every other key which holds a time.

The times of the platform were not checked either. The platform now takes an ISO-8601 duration
only, for every key which holds a time, and it names both readings of a number without a unit.

#### The decision

The adapter checks `history-time-to-live` at the start, on Spring Boot and on Quarkus, together with
the keys of the job executor. A wrong value joins the same message, so one restart fixes all of
them. The value is read with `Duration.parse` and must be a whole number of days, zero or more, and
at most what the engine counts in an `int`. Zero is allowed, because the engine takes it and
version 1 passed it on: the history cleanup then removes the history of an ended process at its
next run. The engine gets the days as `P<n>D`, so `PT48H` reaches it as `P2D`.

Every other value ends the start, and the message names the key and what to write:

- a number without a unit: "Write 'P30D'" for `30`. The engine would read it as days, but one
  form for every key which holds a time is worth more than the old meaning of a bare number;
- the short form of Spring Boot and Quarkus, such as `30d`: its ISO form;
- hours, minutes or seconds: the whole days on both sides, such as 'P1D' or 'P2D' for `PT36H`;
- weeks, which `Duration.parse` does not read: the days, such as 'P14D' for `P2W`;
- months and years: they have no fixed number of days, so the message asks for the days;
- a negative or empty value, and one which is no ISO-8601 duration at all.

The default stays `P180D`.

The keys of version 1 and of the engine's Quarkus extension still end the start.
`camunda.bpm.generic-properties.properties.history-time-to-live` used to get the general hint
about a `ProcessEnginePlugin`. It now names the new key, as
`quarkus.camunda.generic-config.history-time-to-live` did already, and both hints say that the value
is a duration of whole days, such as 'P30D' for 30 days.

The message for a number without a unit in a key of the job executor now names both readings, as
the platform does: "'PT5M' if you meant 300000 milliseconds, or 'PT83H20M' if you meant 300000
seconds". Zero and a negative number get their own sentence, because their two readings are the
same. Which values end the start does not change.

#### Where it is referred to

- `Camunda7HistoryTimeToLive` (type javadoc), `Camunda7JobExecutorSettings` (the message for a
  number without a unit)
- `Camunda7VersionOneKeys` (Spring Boot)
- the tests `Camunda7HistoryTimeToLiveTest` (core and Spring Boot),
  `Camunda7HistoryTimeToLiveWithoutUnitTest` and `Camunda7HistoryTimeToLivePartOfADayTest`
  (Quarkus)

### 77. A compensation handler runs in its own transaction

VanillaBP has to solve this and not only describe it, because the same business code must behave the
same on different BPMS.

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

This entry supersedes decision 35. It said that a compensation runs in one transaction, and that the
deployment warns about it. The warning is gone. Decisions 5 and 29 and the decision about the
transaction boundaries of version 1 name this entry now.

The list of watched settings in decision 61 has `customEventHandlers` and `customJobHandlers` now. A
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
