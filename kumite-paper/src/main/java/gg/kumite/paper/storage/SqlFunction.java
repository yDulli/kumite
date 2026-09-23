package gg.kumite.paper.storage;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Database work that runs with a pooled connection.
 *
 * @param <T> result type
 */
@FunctionalInterface
public interface SqlFunction<T> {

    T apply(Connection connection) throws SQLException;
}
