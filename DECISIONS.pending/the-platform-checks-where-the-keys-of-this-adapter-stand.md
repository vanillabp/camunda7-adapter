### The platform checks where the keys of this adapter stand, and this adapter names them

**What.** The platform ends the start for a key below an adapter id whose type does not read it. For
that, each adapter publishes a bean `AdapterConfigurationKeys` with its type and its keys.
`Camunda7ConfigurationKeys` in `core` is the list of this adapter, for both platforms. The module with
the web applications names its keys below `webapps` in a bean of its own, and the platform adds the
two up.

**Why.** The check of this adapter left a key alone where any other part read it as well. With three
adapter types that has a gap: next to a fork of Camunda 7, a key of the family below the id of a third
type passed. Only the platform sees all types.

**What went away.** The class Camunda7KeysBelowOtherAdapters, the class which ran it on Spring Boot, the
recorder and the build step for Quarkus, and the check of the keys a fork declares.

**What the list needs.** A key which is read and not named can end a start which is right: where a fork
names the same key, the platform takes it for the fork's alone. So a test of each platform compares
the list with everything the platform binds below an adapter id, at all four levels. Two keys at a task
only end the start with a message of this adapter. They are read there, so they are named there.

**The forks.** The keys a fork declares through `Camunda7AdditionalKeys` are part of the list. The type
comes from `Camunda7Adapter.ADAPTER_TYPE`. So a fork names its own keys for its own type without a line
of code.

**What this replaces.** In decision 74 the section "Keys of this adapter below the id of another type",
and in decision 72 what is said about a declared key below the id of another type. The rest of both
holds.

Where this is referred to: `Camunda7ConfigurationKeys` in `core`, `Camunda7AdapterBeanRegistrar` in
`spring-boot`, `Camunda7WebappsAutoConfiguration` in `spring-boot-webapps`, `Camunda7EngineProducer`
and `Camunda7QuarkusAdditionalKeys` in `quarkus/runtime`. Tests: `EveryKeyIsNamedForThePlatformTest` of
both platforms, `EveryWebappsKeyIsNamedForThePlatformTest`, `KeysBelowAnotherAdapterTypeTest` and
`Camunda7KeysBelowAnotherAdapterTypeEndTheStartTest`.
