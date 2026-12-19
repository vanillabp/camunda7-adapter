package io.vanillabp.camunda7.it;

import java.util.Arrays;
import java.util.List;

import org.springframework.context.ApplicationContext;

import io.vanillabp.integration.adapter.migration.config.MigrationAdapterProperties;
import io.vanillabp.integration.test.utils.startup.StartupFindingsReader;
import io.vanillabp.integration.test.utils.startup.StartupFindingsReader.StartupFinding;

/**
 * What a start of the test application found, one entry per finding. A test asserts all the
 * words it expects on ONE finding. Read from the whole output, two halves taken from two
 * different findings would pass as well.
 */
final class StartupFindingsOf {

  private StartupFindingsOf() {
  }

  /**
   * Reads the findings of a running application. Read them before the application is closed.
   *
   * @param application The application, still open
   * @return One entry per finding, in the order they were found
   */
  static List<StartupFinding> theApplication(
      final ApplicationContext application) {

    return StartupFindingsReader.findingsOf(application.getBean(MigrationAdapterProperties.class));

  }

  /**
   * Whether one finding holds all the given words. The words are looked for in the finding as
   * one line, its scope and its message, so a phrase may be in either half.
   *
   * @param findings The findings of one start
   * @param words What one finding has to hold
   * @return <code>true</code> where one finding holds every word
   */
  static boolean oneOf(
      final List<StartupFinding> findings,
      final String... words) {

    return findings
        .stream()
        .map(StartupFinding::entry)
        .anyMatch(entry -> Arrays
            .stream(words)
            .allMatch(entry::contains));

  }

  /**
   * Whether no finding holds the given words.
   *
   * @param findings The findings of one start
   * @param words What no finding may hold
   * @return <code>true</code> where no finding holds it
   */
  static boolean noneOf(
      final List<StartupFinding> findings,
      final String words) {

    return findings
        .stream()
        .map(StartupFinding::entry)
        .noneMatch(entry -> entry.contains(words));

  }

}
