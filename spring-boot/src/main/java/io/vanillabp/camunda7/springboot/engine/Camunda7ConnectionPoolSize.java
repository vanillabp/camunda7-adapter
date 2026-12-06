package io.vanillabp.camunda7.springboot.engine;

import java.sql.SQLException;
import java.util.OptionalInt;

import javax.sql.DataSource;

import org.springframework.util.ClassUtils;

import com.zaxxer.hikari.HikariDataSource;

/**
 * Reads how many connections the datasource of an engine opens at most, for the warning about a
 * job executor with more threads than that (see
 * {@code Camunda7JobExecutorSettings.connectionPoolWarning}).
 * <p>
 * Spring Boot's default pool is HikariCP, and only HikariCP is read. A datasource of another kind
 * gives no number, and then the adapter says nothing: a guess would be a wrong warning. HikariCP
 * is an optional dependency of this module, so it is touched only when it is on the classpath.
 */
final class Camunda7ConnectionPoolSize {

  private static final boolean HIKARI_PRESENT = ClassUtils
      .isPresent("com.zaxxer.hikari.HikariDataSource", Camunda7ConnectionPoolSize.class.getClassLoader());

  private Camunda7ConnectionPoolSize() {
    // static helper
  }

  /**
   * The most connections the datasource opens.
   *
   * @param dataSource The datasource the engine runs on, also behind a wrapper which unwraps to
   *        HikariCP
   * @return The maximum size of its pool, empty if it is no HikariCP pool
   */
  static OptionalInt of(
      final DataSource dataSource) {

    if (!HIKARI_PRESENT || (dataSource == null)) {
      return OptionalInt.empty();
    }
    return Hikari.maximumPoolSizeOf(dataSource);

  }

  /** Kept apart, so that the class HikariDataSource is loaded only if it exists. */
  private static final class Hikari {

    private Hikari() {
      // static helper
    }

    static OptionalInt maximumPoolSizeOf(
        final DataSource dataSource) {

      try {
        if (dataSource.isWrapperFor(HikariDataSource.class)) {
          return OptionalInt.of(dataSource.unwrap(HikariDataSource.class).getMaximumPoolSize());
        }
      } catch (SQLException e) {
        // a wrapper which cannot say what it wraps gives no number
      }
      return OptionalInt.empty();

    }

  }

}
