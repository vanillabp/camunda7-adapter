package io.vanillabp.camunda7.engine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;

import org.camunda.bpm.engine.ProcessEngine;
import org.camunda.bpm.engine.impl.cfg.StandaloneInMemProcessEngineConfiguration;
import org.camunda.bpm.engine.runtime.Job;
import org.camunda.bpm.model.bpmn.Bpmn;
import org.h2.util.DateTimeUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import io.vanillabp.integration.test.utils.SuppressOutputExtension;

/**
 * The queries a scaler reads to know when an embedded engine has work again, run word for word
 * against the tables the engine creates. The wiki page "Scaling to zero" of this adapter prints
 * the same two statements. When one of them changes here, it changes there as well.
 * <p>
 * Each test asks the engine first, with its own {@code JobQuery}. Then it stops the engine and
 * asks the database, because a scaler asks while no pod runs.
 * <p>
 * The JVM runs in a zone far from UTC while these tests run, with an offset which is not a
 * whole hour. The engine writes <code>DUEDATE_</code> without a zone, in the clock of the
 * application. A query which compares it in another zone is wrong by that offset, and this
 * zone makes such a mistake show.
 */
@ExtendWith(SuppressOutputExtension.class)
public class Camunda7NextDueJobQueryTest {

  /** The earliest due moment. It is the query of the wiki page, word for word. */
  static final String EARLIEST_DUE_MOMENT = """
      SELECT MIN(COALESCE(DUEDATE_, localtimestamp)) FROM ACT_RU_JOB
       WHERE SUSPENSION_STATE_ = 1 AND RETRIES_ > 0""";

  /** The number of jobs due now. It is the query of the wiki page, word for word. */
  static final String DUE_NOW = """
      SELECT COUNT(*) FROM ACT_RU_JOB
       WHERE SUSPENSION_STATE_ = 1 AND RETRIES_ > 0
         AND COALESCE(DUEDATE_, localtimestamp) <= localtimestamp""";

  /** Nepal: five hours and 45 minutes ahead of UTC, all year. */
  private static final ZoneId APPLICATION_ZONE = ZoneId.of("Asia/Kathmandu");

  private static final String DATABASE = "jdbc:h2:mem:c7-next-due-job;DB_CLOSE_DELAY=-1";

  private TimeZone zoneBefore;

  private ProcessEngine engine;

  @BeforeEach
  public void startTheEngineInAZoneFarFromUtc() {

    zoneBefore = TimeZone.getDefault();
    TimeZone.setDefault(TimeZone.getTimeZone(APPLICATION_ZONE));
    // H2 keeps the zone it read first. A session it opens from now on is in this one
    DateTimeUtils.resetCalendar();

    final var configuration = new StandaloneInMemProcessEngineConfiguration();
    configuration.setProcessEngineName("c7-next-due-job");
    configuration.setJdbcUrl(DATABASE);
    // the tables stay when the engine stops, so the queries run against a stopped engine
    configuration.setDatabaseSchemaUpdate("true");
    configuration.setHistoryTimeToLive("P180D");
    configuration.setJobExecutorActivate(false);
    engine = configuration.buildProcessEngine();

    engine
        .getRepositoryService()
        .createDeployment()
        .addModelInstance(
            "timer.bpmn",
            Bpmn
                .createExecutableProcess("TimerProcess")
                .startEvent()
                .intermediateCatchEvent()
                .timerWithDate("${dueAt}")
                .endEvent()
                .done())
        .addModelInstance(
            "async.bpmn",
            Bpmn
                .createExecutableProcess("AsyncProcess")
                .startEvent()
                .serviceTask()
                .camundaAsyncBefore()
                .camundaExpression("${true}")
                .endEvent()
                .done())
        .deploy();

  }

  @AfterEach
  public void dropTheTablesAndRestoreTheZone() throws SQLException {

    try {
      if (engine != null) {
        engine.close();
      }
      try (var connection = connectToTheDatabase(); var statement = connection.createStatement()) {
        statement.execute("DROP ALL OBJECTS");
      }
    } finally {
      TimeZone.setDefault(zoneBefore);
      DateTimeUtils.resetCalendar();
    }

  }

  @Test
  @DisplayName("The earliest due moment is the due date of the job the engine names first, in the zone of the application")
  public void theEarliestDueMomentIsTheEnginesFirstJob() throws SQLException {

    final var now = new Date();
    startATimer(now, Duration.ofHours(2));
    startATimer(now, Duration.ofHours(1));

    final var first = engine
        .getManagementService()
        .createJobQuery()
        .active()
        .withRetriesLeft()
        .orderByJobDuedate()
        .asc()
        .list()
        .getFirst();
    final var inTheApplicationsZone = LocalDateTime.ofInstant(first.getDuedate().toInstant(), APPLICATION_ZONE);
    engine.close();
    engine = null;

    final var earliest = earliestDueMoment();

    assertEquals(
        inTheApplicationsZone.truncatedTo(ChronoUnit.MILLIS),
        earliest.truncatedTo(ChronoUnit.MILLIS),
        "the query names the due date of the engine's first job, as the application's clock read it");
    assertNotEquals(
        LocalDateTime.ofInstant(first.getDuedate().toInstant(), ZoneOffset.UTC).truncatedTo(ChronoUnit.MILLIS),
        earliest.truncatedTo(ChronoUnit.MILLIS),
        "the column holds no UTC time of day, so a scaler which compares in UTC is wrong by the offset");
    assertEquals(0, dueNow(), "neither timer is due yet");

  }

  @Test
  @DisplayName("What is due now is what the engine would run now, at the edges as well")
  public void theCountIsWhatTheEngineWouldRunNow() throws SQLException {

    final var now = new Date();
    // due a second ago: counts
    startATimer(now, Duration.ofSeconds(-1));
    // due in an hour: does not count
    startATimer(now, Duration.ofHours(1));
    // an asynchronous continuation has no due date and is due at once: counts
    engine.getRuntimeService().startProcessInstanceByKey("AsyncProcess");
    // due, but its workflow is suspended: never counts
    final var suspended = startATimer(now, Duration.ofSeconds(-1));
    engine.getRuntimeService().suspendProcessInstanceById(suspended);
    // due, but without retries: waits for a person, never counts
    final var failed = startATimer(now, Duration.ofSeconds(-1));
    engine.getManagementService().setJobRetries(jobOf(failed).getId(), 0);

    final var theEngineWouldRun = engine
        .getManagementService()
        .createJobQuery()
        .active()
        .executable()
        .count();
    engine.close();
    engine = null;

    assertEquals(2, theEngineWouldRun, "the engine runs the timer due a second ago and the continuation");
    assertEquals(theEngineWouldRun, dueNow(), "the query counts what the engine would run");

  }

  @Test
  @DisplayName("No index of the engine answers the queries, so each of them reads the whole table")
  public void noIndexAnswersTheQueries() throws SQLException {

    engine.close();
    engine = null;

    final var indexedColumns = new ArrayList<String>();
    try (var connection = connectToTheDatabase(); var indexes = connection.getMetaData().getIndexInfo(null, null,
        "ACT_RU_JOB", false, false)) {
      while (indexes.next()) {
        indexedColumns.add(indexes.getString("COLUMN_NAME"));
      }
    }

    assertTrue(!indexedColumns.isEmpty(), "the engine creates indexes on ACT_RU_JOB, so the question was asked right");
    for (final var column : List.of("DUEDATE_", "RETRIES_", "SUSPENSION_STATE_")) {
      assertTrue(
          !indexedColumns.contains(column),
          () -> "the engine indexes "
              + column
              + " now. The wiki page about scaling to zero says that no index answers the queries: "
              + indexedColumns);
    }

  }

  /** Starts a workflow which waits in a timer due at the given distance from now. */
  private String startATimer(
      final Date now,
      final Duration fromNow) {

    return engine
        .getRuntimeService()
        .startProcessInstanceByKey(
            "TimerProcess",
            Map.of("dueAt", Date.from(now.toInstant().plus(fromNow))))
        .getId();

  }

  private Job jobOf(
      final String processInstanceId) {

    return engine
        .getManagementService()
        .createJobQuery()
        .processInstanceId(processInstanceId)
        .singleResult();

  }

  private static LocalDateTime earliestDueMoment() throws SQLException {

    try (var connection = connectToTheDatabase(); var statement = connection.createStatement(); var result = statement
        .executeQuery(EARLIEST_DUE_MOMENT)) {
      result.next();
      return result.getObject(1, LocalDateTime.class);
    }

  }

  private static long dueNow() throws SQLException {

    try (var connection = connectToTheDatabase(); var statement = connection.createStatement(); var result = statement
        .executeQuery(DUE_NOW)) {
      result.next();
      return result.getLong(1);
    }

  }

  /** The user and password are the defaults of H2, which the engine connects with, too. */
  private static Connection connectToTheDatabase() throws SQLException {

    return DriverManager.getConnection(DATABASE, "sa", "");

  }

}
