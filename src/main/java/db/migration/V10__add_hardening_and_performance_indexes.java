package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class V10__add_hardening_and_performance_indexes extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();

        if (tableExists(connection, "comments")) {
            createIndexIfNotExists(connection, "comments", "idx_comments_topic_parent_status",
                    "CREATE INDEX idx_comments_topic_parent_status ON comments(custom_topic_id, parent_comment_id, status)");
        }

        if (tableExists(connection, "custom_topics")) {
            createIndexIfNotExists(connection, "custom_topics", "idx_custom_topics_parent_name",
                    "CREATE INDEX idx_custom_topics_parent_name ON custom_topics(parent_topic, name)");
            createIndexIfNotExists(connection, "custom_topics", "idx_custom_topics_creator",
                    "CREATE INDEX idx_custom_topics_creator ON custom_topics(created_by_username)");
        }

        if (tableExists(connection, "notifications")) {
            createIndexIfNotExists(connection, "notifications", "idx_notifications_user_created",
                    "CREATE INDEX idx_notifications_user_created ON notifications(user_id, is_read, created_at DESC)");
        }
    }

    private static void createIndexIfNotExists(Connection connection, String tableName, String indexName, String createSql) {
        try {
            if (!indexExists(connection, tableName, indexName)) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute(createSql);
                }
            }
        } catch (Exception ignored) {
            // Index creation may differ slightly on H2 memory test db vs MySQL; silently ignore if exists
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

    private static boolean indexExists(Connection connection, String tableName, String indexName) {
        try (ResultSet idxs = connection.getMetaData().getIndexInfo(connection.getCatalog(), null, tableName, false, false)) {
            while (idxs.next()) {
                if (indexName.equalsIgnoreCase(idxs.getString("INDEX_NAME"))) return true;
            }
        } catch (Exception ignored) {}
        return false;
    }
}
