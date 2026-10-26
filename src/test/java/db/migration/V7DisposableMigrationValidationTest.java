package db.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;

import static org.assertj.core.api.Assertions.assertThat;

@org.junit.jupiter.api.Disabled("Historical disposable validation test")
public class V7DisposableMigrationValidationTest {

    private static final String DB_URL = "jdbc:mysql://localhost:3306/mann_ki_aawaj_disposable_val_20261010?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";

    @Test
    void testV7MigrationOnDisposableDatabase() throws Exception {
        String dbUser = System.getProperty("test.db.user", "root");
        String dbPass = System.getProperty("test.db.password", "Root");

        Flyway flyway = Flyway.configure()
                .dataSource(DB_URL, dbUser, dbPass)
                .locations("classpath:db/migration")
                .load();

        var result = flyway.migrate();
        System.out.println("Flyway migrations executed: " + result.migrationsExecuted);

        try (Connection conn = DriverManager.getConnection(DB_URL, dbUser, dbPass)) {
            // 1. Verify V7 is recorded as success
            try (var rs = conn.createStatement().executeQuery("SELECT version, description, success FROM flyway_schema_history WHERE version = '7'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("description")).isEqualTo("create pulse schema");
                assertThat(rs.getInt("success")).isEqualTo(1);
            }

            // 2. Verify all 5 new tables exist
            String[] expectedTables = {
                    "pulse_sources",
                    "pulse_candidates",
                    "pulse_items",
                    "pulse_audit_logs",
                    "pulse_reactions"
            };
            for (String tbl : expectedTables) {
                try (ResultSet rs = conn.getMetaData().getTables(conn.getCatalog(), null, tbl, new String[]{"TABLE"})) {
                    assertThat(rs.next()).as("Table " + tbl + " should exist").isTrue();
                }
            }

            // 3. Verify columns added to comments and posts
            try (ResultSet rs = conn.getMetaData().getColumns(conn.getCatalog(), null, "comments", "pulse_item_id")) {
                assertThat(rs.next()).as("comments.pulse_item_id should exist").isTrue();
                assertThat(rs.getString("IS_NULLABLE")).isEqualTo("YES");
            }

            try (ResultSet rs = conn.getMetaData().getColumns(conn.getCatalog(), null, "posts", "pulse_item_id")) {
                assertThat(rs.next()).as("posts.pulse_item_id should exist").isTrue();
                assertThat(rs.getString("IS_NULLABLE")).isEqualTo("YES");
            }

            // 4. Verify indexes
            try (ResultSet rs = conn.getMetaData().getIndexInfo(conn.getCatalog(), null, "comments", false, false)) {
                boolean found = false;
                while (rs.next()) {
                    if ("idx_comments_pulse_parent_status".equalsIgnoreCase(rs.getString("INDEX_NAME"))) {
                        found = true;
                        break;
                    }
                }
                assertThat(found).as("idx_comments_pulse_parent_status index should exist").isTrue();
            }

            try (ResultSet rs = conn.getMetaData().getIndexInfo(conn.getCatalog(), null, "posts", false, false)) {
                boolean found = false;
                while (rs.next()) {
                    if ("idx_posts_pulse_item".equalsIgnoreCase(rs.getString("INDEX_NAME"))) {
                        found = true;
                        break;
                    }
                }
                assertThat(found).as("idx_posts_pulse_item index should exist").isTrue();
            }

            // 5. Verify Foreign Key on pulse_audit_logs is SET NULL
            try (ResultSet rs = conn.getMetaData().getImportedKeys(conn.getCatalog(), null, "pulse_audit_logs")) {
                boolean foundFk = false;
                while (rs.next()) {
                    if ("pulse_items".equalsIgnoreCase(rs.getString("PKTABLE_NAME"))
                            && "pulse_item_id".equalsIgnoreCase(rs.getString("FKCOLUMN_NAME"))) {
                        foundFk = true;
                        int deleteRule = rs.getInt("DELETE_RULE");
                        // DatabaseMetaData.importedKeySetNull is 2
                        assertThat(deleteRule).as("DELETE_RULE should be SET NULL").isEqualTo(java.sql.DatabaseMetaData.importedKeySetNull);
                    }
                }
                assertThat(foundFk).as("FK on pulse_audit_logs should point to pulse_items").isTrue();
            }

            // 6. Test DML compatibility: Clean up previous test pulse rows and insert fresh
            conn.createStatement().execute("DELETE FROM comments WHERE pulse_item_id IS NOT NULL");
            conn.createStatement().execute("DELETE FROM posts WHERE pulse_item_id IS NOT NULL");
            conn.createStatement().execute("DELETE FROM pulse_reactions");
            conn.createStatement().execute("DELETE FROM pulse_audit_logs");
            conn.createStatement().execute("DELETE FROM pulse_items");
            conn.createStatement().execute("DELETE FROM pulse_candidates");
            conn.createStatement().execute("DELETE FROM pulse_sources");

            conn.createStatement().execute("INSERT INTO pulse_sources (name, feed_url, site_url, category, is_active, created_at) " +
                    "VALUES ('Test Source', 'https://example.com/rss', 'https://example.com', 'TECH', 1, NOW())");

            conn.createStatement().execute("INSERT INTO pulse_candidates (source_id, title, summary, content, source_url, source_url_hash, status, created_at) " +
                    "VALUES (LAST_INSERT_ID(), 'Test Candidate', 'Summary text', 'Full content', 'https://example.com/article1', 'e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855', 'PENDING_REVIEW', NOW())");

            conn.createStatement().execute("INSERT INTO pulse_items (candidate_id, title, summary, content, topic, publication_status, placement, moderation_status, published_at, created_at) " +
                    "VALUES (LAST_INSERT_ID(), 'Test Published Pulse', 'Summary', 'Content', 'TECH', 'PUBLISHED', 'FEATURED_PULSE', 'VISIBLE', NOW(), NOW())");

            long pulseItemId;
            try (var rs = conn.createStatement().executeQuery("SELECT LAST_INSERT_ID()")) {
                rs.next();
                pulseItemId = rs.getLong(1);
            }

            // Verify comments can attach to pulse_item_id with null post_id and null custom_topic_id
            try (var rs = conn.createStatement().executeQuery("SELECT id FROM users LIMIT 1")) {
                assertThat(rs.next()).isTrue();
                long sampleUserId = rs.getLong(1);

                conn.createStatement().execute("INSERT INTO comments (pulse_item_id, user_id, author_avatar, original_content, original_language, like_count, status, created_at) " +
                        "VALUES (" + pulseItemId + ", " + sampleUserId + ", '#000000', 'First opinion on pulse', 'EN', 0, 'ACTIVE', NOW())");

                conn.createStatement().execute("INSERT INTO posts (pulse_item_id, user_id, author_avatar, original_content, original_language, topic, type, like_count, comment_count, status, created_at) " +
                        "VALUES (" + pulseItemId + ", " + sampleUserId + ", '#000000', 'User take on pulse article', 'EN', 'TECH', 'TEXT', 0, 0, 'ACTIVE', NOW())");
            }

            System.out.println("All schema, constraints, indexes, and DML validations PASSED on disposable database!");
        }
    }
}
