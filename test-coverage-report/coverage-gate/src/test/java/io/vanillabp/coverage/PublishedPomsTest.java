package io.vanillabp.coverage;

import java.util.Set;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.test.utils.PublishedPoms;
import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * What the POMs of this repository hand an application, checked on the files the build
 * publishes. We ask two things of them, and the build which writes them sees neither.
 * <p>
 * First, a tool which only translates our source stays out of the classpath of the
 * applications which use our artifacts. Lombok and the processors of Spring Boot and
 * Quarkus are read while javac runs. They have nothing left to do once the class file
 * exists. An application asked for a workflow engine, not for them. Every jar it did not
 * ask for is one more thing to scan, to ship and to answer a CVE report about. The scope
 * which says that is {@code provided}. It puts the jar on our own compile path and hands it
 * to nobody.
 * <p>
 * Second, a version in such a file is a version, not the name of a property. Our build
 * resolves a name, because the POM which holds the value is in the reactor. A consumer
 * reads the published file. Where that file names a parent, the consumer resolves it as the
 * newest build of the snapshot, never as the build the child went out with. So the day that
 * parent stops defining the property, the consumer gets only the name.
 * <p>
 * A third check reads how the build is put together. Each module gets the BOM of its own
 * platform through its parents, and no module gets both. Where a module gets both, the
 * first import wins for every library the two have in common, and the module builds with
 * versions the other platform chose.
 * <p>
 * What the check knows sits in {@link PublishedPoms} of the platform's module
 * 'test-utils'. Every repository of VanillaBP can make this mistake, and they all make it
 * in the same way. So the rule lives in one place, and each repository calls it. A copy
 * per repository drifts, and this check is only worth something if it still runs in two
 * years. This test is the caller. It names the file this repository publishes and the
 * tools of this build.
 * <p>
 * This repository publishes the POMs which flatten-maven-plugin writes, so the check reads
 * those files. They are what an application resolves: every version is written out, the
 * scope from a {@code dependencyManagement} is copied into the declaration, and the parent is
 * gone.
 * <p>
 * It is a gate in the module which already gates this repository as a whole. That module
 * is the last of the reactor, so it reads what every other module has published by then.
 */
@ExtendWith(SuppressOutputExtension.class)
public class PublishedPomsTest {

  /**
   * The tools of this build, each as {@code groupId:artifactId}. A tool this repository
   * starts to use belongs in this list, because nothing else knows that it is one. The list
   * names more than the build uses today. So the usual next one is covered as well.
   */
  private static final Set<String> TOOLS_OF_THIS_BUILD = Set
      .of(
          "org.projectlombok:lombok",
          "io.quarkus:quarkus-extension-processor",
          "org.springframework.boot:spring-boot-autoconfigure-processor",
          "org.mapstruct:mapstruct-processor",
          "io.vanillabp:vanillabp-mapstruct-fluent-accessors");

  @Test
  @DisplayName("no POM of this repository hands an application a tool of the build")
  public void noPomHandsAnApplicationAToolOfTheBuild() {

    PublishedPoms
        .ofTheRepositoryUnderTest(PublishedPoms.THE_FLATTENED_POM)
        .handAnApplicationNoToolOfTheBuild(TOOLS_OF_THIS_BUILD);

  }

  @Test
  @DisplayName("no POM of this repository owes a consumer a version it does not carry")
  public void noPomOwesAConsumerAValue() {

    PublishedPoms
        .ofTheRepositoryUnderTest(PublishedPoms.THE_FLATTENED_POM)
        .handAnApplicationNoPropertyInsteadOfAValue();

  }

  @Test
  @DisplayName("no module of this repository gets the BOMs of both platforms")
  public void noModuleGetsTheBomsOfBothPlatforms() {

    PublishedPoms
        .ofTheRepositoryUnderTest(PublishedPoms.THE_FLATTENED_POM)
        .onlyOnePlatformBomPerModule();

  }

}
