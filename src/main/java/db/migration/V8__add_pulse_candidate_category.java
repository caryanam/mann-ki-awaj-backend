package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class V8__add_pulse_candidate_category extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();

        try (Statement statement = connection.createStatement()) {

            // 1. Add category column to pulse_candidates if missing
            if (tableExists(connection, "pulse_candidates")) {
                if (!columnExists(connection, "pulse_candidates", "category")) {
                    statement.execute("ALTER TABLE pulse_candidates ADD COLUMN category VARCHAR(50) NULL DEFAULT 'GENERAL_NEWS'");
                }

                createIndexIfNotExists(connection, "pulse_candidates", "idx_candidate_category_status",
                        "CREATE INDEX idx_candidate_category_status ON pulse_candidates(category, status)");
            }

            // 2. Safe mapping for existing pulse_sources
            if (tableExists(connection, "pulse_sources")) {
                // Map Sports sources (e.g. The Hindu - Cricket)
                statement.executeUpdate(
                        "UPDATE pulse_sources SET category = 'SPORTS' WHERE " +
                                "LOWER(name) LIKE '%cricket%' OR LOWER(name) LIKE '%sport%' OR " +
                                "LOWER(feed_url) LIKE '%cricket%' OR LOWER(feed_url) LIKE '%sport%'");

                // Map Entertainment sources
                statement.executeUpdate(
                        "UPDATE pulse_sources SET category = 'ENTERTAINMENT' WHERE " +
                                "LOWER(name) LIKE '%entertainment%' OR LOWER(name) LIKE '%cinema%' OR LOWER(name) LIKE '%movie%' OR " +
                                "LOWER(feed_url) LIKE '%entertainment%' OR LOWER(feed_url) LIKE '%cinema%'");

                // Map Technology sources
                statement.executeUpdate(
                        "UPDATE pulse_sources SET category = 'TECHNOLOGY' WHERE " +
                                "LOWER(name) LIKE '%tech%' OR LOWER(name) LIKE '%gadget%' OR " +
                                "LOWER(feed_url) LIKE '%tech%' OR LOWER(feed_url) LIKE '%gadget%'");

                // Map General News sources
                statement.executeUpdate(
                        "UPDATE pulse_sources SET category = 'GENERAL_NEWS' WHERE " +
                                "category IS NULL OR category IN ('GENERAL', 'WORLD', 'NEWS', 'NATIONAL')");
            }

            // 3. Backfill pulse_candidates from their parent source's category
            if (tableExists(connection, "pulse_candidates") && tableExists(connection, "pulse_sources")) {
                statement.executeUpdate(
                        "UPDATE pulse_candidates c " +
                                "INNER JOIN pulse_sources s ON c.source_id = s.id " +
                                "SET c.category = s.category " +
                                "WHERE c.category IS NULL OR c.category = 'GENERAL_NEWS'");

                statement.executeUpdate(
                        "UPDATE pulse_candidates SET category = 'GENERAL_NEWS' WHERE category IS NULL");
            }
        }
    }

    private static boolean tableExists(Connection connection, String tableName) throws SQLException {
        try (ResultSet rows = connection.getMetaData().getTables(connection.getCatalog(), null, null, new String[]{"TABLE"})) {
            while (rows.next()) {
                if (tableName.equalsIgnoreCase(rows.getString("TABLE_NAME"))) return true;
            }
        }
        return false;
    }

    private static boolean columnExists(Connection connection, String tableName, String columnName) throws SQLException {
        try (ResultSet cols = connection.getMetaData().getColumns(connection.getCatalog(), null, null, null)) {
            while (cols.next()) {
                if (tableName.equalsIgnoreCase(cols.getString("TABLE_NAME"))
                        && columnName.equalsIgnoreCase(cols.getString("COLUMN_NAME"))) return true;
            }
        }
        return false;
    }

    private static boolean indexExists(Connection connection, String tableName, String indexName) {
        try (ResultSet idxs = connection.getMetaData().getIndexInfo(connection.getCatalog(), null, tableName, false, false)) {
            while (idxs.next()) {
                if (indexName.equalsIgnoreCase(idxs.getString("INDEX_NAME"))) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }

    private static void createIndexIfNotExists(Connection connection, String tableName, String indexName, String createSql) {
        try {
            if (!indexExists(connection, tableName, indexName)) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute(createSql);
                }
            }
        } catch (Exception ignored) {
            // Index creation may differ slightly on H2 memory test db vs MySQL; silently ignore if created
        }
    }
}
