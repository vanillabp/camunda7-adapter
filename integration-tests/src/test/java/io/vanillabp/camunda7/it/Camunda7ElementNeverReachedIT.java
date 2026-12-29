package io.vanillabp.camunda7.it;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.builder.SpringApplicationBuilder;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * A method which reads the item of a multi-instance element none of its tasks runs in. The core
 * warns about it, because this adapter reports the whole chain around each task.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7ElementNeverReachedIT {

  @Test
  @DisplayName("An element of another branch is warned about, and one of the calling process is not")
  public void onlyTheElementOfAnotherBranchIsWarnedAbout() {

    try (var application = new SpringApplicationBuilder(TestApplication.class)
        .run(
            "--spring.profiles.active=never-reached",
            "--vanillabp.workflow-modules.c7-it.adapters.c7.resources-location=classpath*:c7-it/never-reached",
            "--spring.datasource.url=jdbc:h2:mem:c7-never-reached;DB_CLOSE_DELAY=-1")) {

      final var findings = StartupFindingsOf.theApplication(application);

      assertTrue(
          StartupFindingsOf
              .oneOf(
                  findings,
                  "onAnotherBranch",
                  "reads the item of multi-instance element 'NR_Orders', but none of its tasks runs in that element",
                  "in no multi-instance element"),
          () -> "the method on the other branch: "
              + findings);
      assertTrue(StartupFindingsOf.noneOf(findings, "insideTheElement"), findings::toString);
      // the engine reports the levels of the caller, so this method gets its item
      assertTrue(StartupFindingsOf.noneOf(findings, "inTheCalledProcess"), findings::toString);
    }

  }

}
