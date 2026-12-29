# Contributing

This repository is the VanillaBP adapter for Camunda 7. It implements the adapter SPI (service
provider interface) of the
[platform integration](https://github.com/vanillabp/adapter-platform-integration). The engine runs
embedded in the application, in the application's own transaction. Business code never sees the
adapter. An application is written against
[`spi-for-java`](https://github.com/vanillabp/spi-for-java). The
[wiki](https://github.com/vanillabp/camunda7-adapter/wiki) describes
everything this adapter does for its users.

Where the rules are: [`README.md`](./README.md) explains how the adapter works, module by module
and behaviour by behaviour. Read it first. [`AGENTS.md`](./AGENTS.md) says how work is done here,
in the form an agent reads. [`DECISIONS.md`](./DECISIONS.md) holds the decisions several places
rely on. It is the only thing the code may cite.

## Getting started

Start from the [development workspace](https://github.com/vanillabp/development-workspace). Clone it
with `git clone --recurse-submodules`. This repository builds on `spi-for-java` and
`adapter-platform-integration`, and the workspace holds all three side by side. The [README of the
workspace](https://github.com/vanillabp/development-workspace#readme) says how to build them in
order without published snapshots, and how to open a pull request, with or without the right to push
here. It also shows how a coding agent can take a bug off your hands. The rest of this file is about
this repository.

## Building and testing

You need a JDK 21 or newer, and Maven. There is no Maven wrapper. The workflows build with the JDK
named in `.github/workflows`, currently 25. Use that one if you want to see what the pipeline sees.
The class files stay at Java 21 either way, because the property `version.java` in the root
`pom.xml` says so. Two repositories come first, in this order: `spi-for-java`, then
`adapter-platform-integration`. Build and install them in the workspace, see [Getting
started](#getting-started), or read their [published snapshots](#snapshots).
Then, here:

```bash
mvn spotless:apply
mvn install
```

Run `install`, not `install verify`. `install` already runs every phase of `verify`. Naming both
runs two lifecycles per module and reports every compiler warning twice.

Nothing in this repository needs Docker or a network. The Camunda 7 engine runs embedded, on an
in-memory database. So a full run is cheap compared to the other adapters. That is also why both
platforms test the documented features against a real engine and not against a test double: Spring
Boot in `integration-tests`, Quarkus in `quarkus/integration-tests`. A correct core does not prove
that the glue code of a platform ever calls it.

Two tools read the javadoc, and each one sees a part the other misses. The compiler checks every
class for a broken reference or broken HTML, the package private ones included. The javadoc plugin
checks what the published documentation shows, so it looks at protected and public only. One thing
below protected is shown as well: the fields a serializable class writes into its serialized form.
That is why a private field of an exception needs a comment too.

A missing comment breaks the build. Everything this repository publishes has one now, and the
plugin fails on a warning so that it stays that way. Write the sentence instead of switching the
check off. Write the sentence a reader needs: somebody who wires this repository into an
application reads it, and `@return the value` tells them nothing. A module which publishes nothing
sets `maven.javadoc.skip`, so a test module never needs comments.

The javadoc plugin cannot see an accessor which Lombok generates. The plugin reads the source, and
Lombok writes bytecode. So a published comment names a property in words and does not link a getter
which is not in the file. A published class which gets its constructor from Lombok writes that
constructor out. Otherwise the documentation shows a constructor without parameters, which does not
exist.

Neither tool sees two javadoc blocks in a row. Javadoc keeps the last block before an element and
drops the earlier ones without a word. So a comment somebody wrote and kept up to date appears
nowhere.
[`check-orphaned-javadoc.sh`](https://github.com/vanillabp/maven-release-parent#shared-build-files)
finds this case. A block it reports describes something, usually the element next to it. Move it
back there instead of deleting it.

The build also measures itself. `test-coverage-report/coverage-gate` is the last module of the
reactor. It fails below 85 percent of covered instructions per platform, while the rule is 90. See
[Test coverage](./README.md#test-coverage) for what the gate prints and why the threshold is not
the target.

## Snapshots

If you clone only this repository, Maven takes `spi-for-java` and `adapter-platform-integration`
from the snapshot repository of Maven Central, `https://central.sonatype.com/repository/maven-snapshots/`.
The parent POM `io.vanillabp:release-parent` names that repository, and reading it needs no login.
Every push to `main` of this repository publishes its snapshots there, too, as `io.vanillabp`.

Older snapshots of version 2 are in two GitHub Packages registries, under the groupId
`org.camunda.community.vanillabp`: `https://maven.pkg.github.com/camunda-community-hub/vanillabp-camunda7-adapter`
and `https://maven.pkg.github.com/vanillabp/camunda7-adapter`. Both still answer, but nothing new
goes there under that groupId.

The workflows publish the same snapshots to GitHub Packages of this repository as well, with the
profile `publish-snapshots` of the root POM, and only where the Actions variable `VANILLABP_PUBLISH`
is `true`. The vanillabp organization sets it, a fork does not have it. Once the organization sets
the Actions variable `VANILLABP_SNAPSHOTS_FROM` to `github-packages`, the workflows also read the
snapshots of the other VanillaBP repositories from there, so the rate limit of Maven Central does
not stop them. `.github/maven/settings.xml` says how, and every Maven call of a workflow names it.
On your own machine nothing changes.

## What a POM hands an application

A tool which only compiles our source belongs in scope `provided`. Write the scope at the
declaration in the module which uses the tool. Lombok is such a tool, and so is an annotation
processor. An application asked for a workflow engine. Every jar it did not ask for is one more
thing to ship, and one more thing to answer a CVE (security vulnerability) report about.

`<optional>true</optional>` in a `dependencyManagement` does not help. Maven copies the managed
version, scope and exclusions into a dependency, but not the optional flag. So the POM we publish
says nothing at all about that dependency. Lombok reached the runtime classpath of
every application that way, here and in the platform.

## Declaring what a module uses

A module declares every library its code uses, also one which another dependency brings along
already. Otherwise the module breaks when the other dependency drops that library, although
nobody touched the module. It breaks at `testCompile`, or in the javadoc gate, because javadoc
reads the annotations of every class it resolves. An optional dependency is the worst case: it is
on our own classpath and on nobody else's.

`maven-dependency-plugin` finds both cases. It is not bound to the build, so run it by hand after
a change to the dependencies:

```bash
mvn install -DskipTests dependency:analyze-only
```

It reports two lists, and they need different answers:

- **Used undeclared dependencies.** Declare each one in the module which uses it, with the scope
  it really needs. A library which only the tests use gets scope `test`. Try `test` first. It
  stays at compile scope only if the main code then fails to compile, or fails the javadoc gate.
  A direct declaration with scope `test` can take a library away from the main code, even when
  another dependency brings it at compile scope. The jars of the engine
  are an exception: they come with `camunda-engine` or a starter of the same release, at the same
  version. The root `pom.xml` lists them, and the plugin leaves them out.
- **Unused declared dependencies.** Read them, but do not simply follow them. The plugin reads
  bytecode only. It calls a dependency unused when it is needed at runtime, by javadoc, or by an
  annotation processor: a starter, a Quarkus extension, the engine of JUnit, a JDBC driver. Each
  one we keep has a comment at its declaration which says why.

Whoever removes a dependency runs the full build afterwards: it compiles the code and the tests,
and it runs the javadoc gate. A compile alone does not show that javadoc misses a class.

## How we write

Most people who read this repository read English as a second language, and so does the maintainer.
Long sentences, rare words and stacked nouns slow them down. Write so that nobody has to read a
sentence twice.

Short main sentences, one thought each. One subordinate clause is enough. Active voice. The common
word instead of the rare one: `use` instead of `leverage`, `about` instead of `regarding`, `so`
instead of `consequently`, `has` instead of `possesses`. A technical term stays a technical term, but say what it means the first
time it turns up, and write an abbreviation out once. If a sentence trips you up when you read it
aloud, rewrite it.

This holds for every English text here, the javadoc and comments in the main code and in the
tests, the commit message and the pull request included, and for the [wiki](https://github.com/vanillabp/camunda7-adapter/wiki)
as well. The section `How we write` in [`AGENTS.md`](./AGENTS.md) shows a few sentences before and
after. Nothing a program reads is renamed for the sake of language: type and method names,
configuration keys and artifact coordinates stay as they are, because code in other repositories
points at them.

## What is asked before the code is written

Where a change would make an entry of [`DECISIONS.md`](./DECISIONS.md) untrue, ask before you write
it and wait for the answer. An entry is never edited away: it stays, marked as superseded and
naming its successor, and the new decision takes the next free number.

The second question is the SPI. The platform integration publishes what this adapter implements,
and three other adapters implement it as well. So a change to the SPI is discussed there, and not
worked around here. An adapter may refuse what its BPMS cannot do, with a message which names the
adapter. That is not the same as bending the contract.

## Opening a pull request

Work on a branch of your own and keep one subject per pull request. The description says what
changed and why. It may cite an issue or a conversation, because it records a moment in time. The
code does not.

Check the numbers your branch hands out before you open it. Another branch may have taken the
decision number you used while you were writing, and once a pull request is merged a
`see decision 7` in a Java file can no longer be corrected on GitHub:

```bash
script=$(curl -fsSL https://raw.githubusercontent.com/vanillabp/maven-release-parent/main/.github/scripts/check-decision-numbers.sh) && bash -c "$script"
```

All VanillaBP repositories share this script. It lives in
[maven-release-parent](https://github.com/vanillabp/maven-release-parent#shared-build-files). The
other check scripts run with the same command and their own name.

After you corrected a number,
[`check-decision-citations.sh`](https://github.com/vanillabp/maven-release-parent#shared-build-files)
says whether every citation of a decision still points at an entry of `DECISIONS.md`. The *Checks*
workflow runs it on every pull request.

The *Build and publish snapshots* workflow builds and tests every pull request. It publishes nothing
from a branch. A red check is a finding about your change. When the build fails, the workflow
uploads the log as a test report. Read it and fix what it says. Do not push again just to see
whether the error goes away.

If this is your first pull request in the repository, a maintainer approves the first run of the
workflows. A pull request from a fork builds and tests like any other, because it can read the
snapshots it needs without a login. It cannot publish anything, because GitHub gives it no secrets
of this repository. [What the build of a pull request can
do](https://github.com/vanillabp/development-workspace#what-the-build-of-a-pull-request-can-do) says
more.

`main` has a ruleset which requires two green checks before a merge. `publish` is the build of
that workflow. `orphaned-javadoc-check` is the *Checks* workflow, which runs the script named above. While one of them is red, GitHub does not offer the merge.

## Forks

The Operaton adapter and the CIB seven adapter take the code of this repository by a nightly sync.
Their `bin/sync-from-camunda7.sh` writes the branch `generated` from a commit of this repository,
and their `main` merges it. A line which a fork adds to a synced file comes back as a merge
conflict whenever this repository changes the same place. A file which only the fork's `main`
has is safe: the sync never writes it, so the merge keeps it. Give such a file a name of your
own, so this repository never adds a file with the same name.

### Adding a key in files of your own

`Camunda7AdditionalKeys` in `core` lets a fork add a key below `vanillabp.adapters.<id>.` without
touching a synced file. It works for a key of the job executor and for a key at the adapter level.
See decision 72 in [`DECISIONS.md`](./DECISIONS.md). A fork writes three files, all in `core`. This
is how the Operaton adapter would add `job-executor.acquire-with-skip-locked`:

1. The class, for example `core/src/main/java/io/vanillabp/operaton/engine/OperatonSkipLockedKeys.java`:

   ```java
   public final class OperatonSkipLockedKeys implements OperatonAdditionalKeys {

     static final String ACQUIRE_WITH_SKIP_LOCKED = "job-executor.acquire-with-skip-locked";

     public OperatonSkipLockedKeys() {
     }

     @Override
     public List<OperatonAdditionalKey> keys() {
       return List.of(OperatonAdditionalKey
           .ofBoolean(ACQUIRE_WITH_SKIP_LOCKED)
           .replacesStarterKey("job-executor-acquire-with-skip-locked")
           .replacesExtensionKey("generic-config.job-executor-acquire-with-skip-locked"));
     }

     @Override
     public void applyTo(
         final OperatonAdditionalSettings settings,
         final ProcessEngineConfigurationImpl configuration,
         final JobExecutor jobExecutor) {
       configuration.setJobExecutorAcquireWithSkipLocked(settings
           .booleanOf(ACQUIRE_WITH_SKIP_LOCKED)
           .orElse(false));
     }

   }
   ```

   A check beyond the type goes into `validate`. Its problems join the one message which ends the
   start because of the engine settings.

   `replacesStarterKey` and `replacesExtensionKey` name the old keys which the new key replaces: a
   key of the engine's Spring Boot starter and a key of its Quarkus extension. Write them without
   their prefix, so below `<name>.bpm.` and below `quarkus.<name>.`. Where an application still has
   an old key, the start ends with "Write 'vanillabp.adapters.<id>.job-executor.acquire-with-skip-locked'
   instead.", the same hint the keys of the adapter get. Without them the hint says that nothing
   reads the old key. See decision 75 in [`DECISIONS.md`](./DECISIONS.md).

2. The registration, `core/src/main/resources/META-INF/services/io.vanillabp.operaton.engine.OperatonAdditionalKeys`,
   with one line: `io.vanillabp.operaton.engine.OperatonSkipLockedKeys`. It belongs in `core`, so
   both platforms find it. The synced tests of `core` allow it: they look only for their own test
   class.

3. The description for the IDE, `core/src/main/resources/META-INF/spring-configuration-metadata.json`.
   It describes the key under the adapter id which is also the adapter type, with its type, a
   description and the default:

   ```json
   {
     "properties": [
       {
         "name": "vanillabp.adapters.operaton.job-executor.acquire-with-skip-locked",
         "type": "java.lang.Boolean",
         "description": "Whether the job executor fetches its jobs with SKIP LOCKED.",
         "defaultValue": false
       }
     ]
   }
   ```

   The configuration processor of the module `spring-boot` reads only one hand-written file, and
   that file is synced. Spring Boot's tools merge the metadata of every jar, so they find a second
   file in the jar of `core` as well. `EveryAdditionalKeyIsKnownToTheIdeTest` fails while a key has
   no description there.

Nothing else is needed. Both platforms find the class through `ServiceLoader`, read the key as text
and parse it with the same rules. On Spring Boot the adapter binds each declared key with the bind
handlers of the platform, so the check for keys nobody reads counts it as read. A key next to it
which nobody declares still ends the start. On Quarkus the adapter tells the configuration to leave
exactly the declared names alone, and a key next to them ends the start there as well. The
declared keys are also part of what the adapter names to the platform, see `Camunda7ConfigurationKeys`.
So the start ends where one stands below the id of another adapter type.

A fork cannot declare:

- a key the adapter reads itself, such as `job-executor.lock-time`. The start ends and says so.
- an old key which another key replaces already, or which the adapter has a hint for, such as the
  starter key `history-level`. The start ends and names both.
- a value which is not a `Boolean`, an `Integer`, a `Long` or a `String`. A list needs a new type
  here first.

A test of a fork writes the line in `META-INF/services` itself, and takes the file name from the
class (`addAsServiceProvider` on Quarkus, `SpringBootTestApplication` on Spring Boot). A file in
the test resources keeps its name in the sync, while the recipe renames the class it names. The
tests of this repository do it that way, see `Camunda7AdditionalKeysTest` of each platform.

## License

VanillaBP is published under the [Apache License, Version 2.0](./LICENSE), and by contributing you
agree that your contribution is licensed the same way. [`NOTICE`](./NOTICE) names who holds the
copyright.
