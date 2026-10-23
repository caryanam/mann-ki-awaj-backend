package db.migration;

import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class V9__add_topic_cover_description_and_fix_emojis extends BaseJavaMigration {

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();

        try (Statement statement = connection.createStatement()) {

            // 1. Add description and image_url columns to custom_topics if missing
            if (tableExists(connection, "custom_topics")) {
                if (!columnExists(connection, "custom_topics", "description")) {
                    statement.execute("ALTER TABLE custom_topics ADD COLUMN description VARCHAR(300) NULL");
                }
                if (!columnExists(connection, "custom_topics", "image_url")) {
                    statement.execute("ALTER TABLE custom_topics ADD COLUMN image_url VARCHAR(500) NULL");
                }
            }

            // 2. Backfill description and image_url from confirmed intro comments
            if (tableExists(connection, "custom_topics") && tableExists(connection, "comments")) {
                // Topic 26: CARS
                executeUpdate(connection, "UPDATE custom_topics SET description = ?, image_url = ? WHERE id = 26",
                        "carssssss", "/uploads/b2879205-7815-4dac-9b27-d8c621f1f6a4.jpg");

                // Topic 25: GUNS
                executeUpdate(connection, "UPDATE custom_topics SET description = ?, image_url = ? WHERE id = 25",
                        "Guns are important", "/uploads/22586ba5-7adb-48ab-adf9-5628a0eea5c8.jpg");

                // Topic 17: NIRAJ (image only, omit gibberish)
                executeUpdate(connection, "UPDATE custom_topics SET image_url = ? WHERE id = 17",
                        "/uploads/db5a68a4-7703-41a2-a9ae-bb63a1233ac8.jpg");

                // Topic 15: MONEY
                executeUpdate(connection, "UPDATE custom_topics SET description = ?, image_url = ? WHERE id = 15",
                        "money is everything", "/uploads/d328675f-9fa8-4ca8-ab22-8f4bc0f74ae9.jpg");

                // Topic 14: SPORTCAR
                executeUpdate(connection, "UPDATE custom_topics SET description = ?, image_url = ? WHERE id = 14",
                        "sport car", "/uploads/d0007fce-db97-4417-b4f9-03ad93c1a15f.jpg");

                // Topic 6: JABWEMETREVIEW
                executeUpdate(connection, "UPDATE custom_topics SET description = ?, image_url = ? WHERE id = 6",
                        "its very nice", "/uploads/f8eac1e9-02a3-4724-8b6a-4c0acc72b554.png");

                // Topic 5: MYWORKLIFE
                executeUpdate(connection, "UPDATE custom_topics SET description = ? WHERE id = 5",
                        "i'm happy here");

                // Seeded topics 19-24 descriptions
                executeUpdate(connection, "UPDATE custom_topics SET description = ? WHERE id = 19",
                        "Welcome to the Mental Health Awareness space. Feel free to share your thoughts, challenges, and coping strategies.");
                executeUpdate(connection, "UPDATE custom_topics SET description = ? WHERE id = 20",
                        "Personal habits shape our future. What is one positive routine you started recently?");
                executeUpdate(connection, "UPDATE custom_topics SET description = ? WHERE id = 21",
                        "Healthy boundaries are the foundation of any lasting relationship.");
                executeUpdate(connection, "UPDATE custom_topics SET description = ? WHERE id = 22",
                        "10 minutes of silence every morning sets a completely different tone for the day.");
                executeUpdate(connection, "UPDATE custom_topics SET description = ? WHERE id = 23",
                        "When navigating a career shift, focus on transferable skills and persistence.");
                executeUpdate(connection, "UPDATE custom_topics SET description = ? WHERE id = 24",
                        "Every small step forward is still progress. Keep showing up for yourself.");

                // 3. Soft-delete only confirmed auto-created/seeded intro comments
                statement.executeUpdate(
                        "UPDATE comments SET status = 'DELETED' WHERE id IN (105, 104, 93, 82, 81, 44, 41, 17, 16, 94, 96, 97, 98, 99, 100)");

                // 4. Fix corrupted emoji icons for rows 19-24
                executeUpdate(connection, "UPDATE custom_topics SET icon = ? WHERE id = 19", "🧠");
                executeUpdate(connection, "UPDATE custom_topics SET icon = ? WHERE id = 20", "🌱");
                executeUpdate(connection, "UPDATE custom_topics SET icon = ? WHERE id = 21", "❤️");
                executeUpdate(connection, "UPDATE custom_topics SET icon = ? WHERE id = 22", "🧘");
                executeUpdate(connection, "UPDATE custom_topics SET icon = ? WHERE id = 23", "🧭");
                executeUpdate(connection, "UPDATE custom_topics SET icon = ? WHERE id = 24", "✨");
            }
        }
    }

    private static void executeUpdate(Connection connection, String sql, String... params) throws SQLException {
        try (PreparedStatement ps = connection.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setString(i + 1, params[i]);
            }
            ps.executeUpdate();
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
}
