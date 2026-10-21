package db.migration;

import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

public class PreMigrationSnapshotCapture {

    private static final String DB_URL = "jdbc:mysql://localhost:3306/mann_ki_aawaj?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";

    @Test
    void captureSnapshot() throws Exception {
        String dbUser = "root";
        String dbPass = "Root";

        try (Connection conn = DriverManager.getConnection(DB_URL, dbUser, dbPass);
             Statement stmt = conn.createStatement()) {

            System.out.println("=== PRE-MIGRATION SNAPSHOT (mann_ki_aawaj) ===");

            // 1. Host & Database verification
            try (ResultSet rs = stmt.executeQuery("SELECT @@hostname, @@port, DATABASE()")) {
                if (rs.next()) {
                    System.out.println("Host: " + rs.getString(1) + ", Port: " + rs.getString(2) + ", Database: " + rs.getString(3));
                }
            }

            // 2. Flyway Schema History
            try (ResultSet rs = stmt.executeQuery("SELECT installed_rank, version, description, success, installed_on FROM flyway_schema_history ORDER BY installed_rank")) {
                System.out.println("\n--- Flyway Schema History ---");
                while (rs.next()) {
                    System.out.printf("Rank %d | Version %s | Desc: %s | Success: %d | On: %s%n",
                            rs.getInt("installed_rank"), rs.getString("version"), rs.getString("description"),
                            rs.getInt("success"), rs.getString("installed_on"));
                }
            }

            // 3. Pulse Sources
            try (ResultSet rs = stmt.executeQuery("SELECT id, name, category, feed_url, is_active FROM pulse_sources ORDER BY id")) {
                System.out.println("\n--- Pulse Sources ---");
                while (rs.next()) {
                    System.out.printf("Source %d | Name: %s | Category: %s | Active: %b%n",
                            rs.getLong("id"), rs.getString("name"), rs.getString("category"), rs.getBoolean("is_active"));
                }
            }

            // 4. Candidate breakdown
            try (ResultSet rs = stmt.executeQuery("SELECT status, source_id, count(*) as cnt FROM pulse_candidates GROUP BY status, source_id ORDER BY source_id, status")) {
                System.out.println("\n--- Candidates by Status & Source ---");
                while (rs.next()) {
                    System.out.printf("Source %d | Status %s | Count: %d%n",
                            rs.getLong("source_id"), rs.getString("status"), rs.getLong("cnt"));
                }
            }

            // 5. Total Candidates & column check
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pulse_candidates")) {
                if (rs.next()) System.out.println("Total Candidates: " + rs.getLong(1));
            }
            try (ResultSet rs = conn.getMetaData().getColumns(conn.getCatalog(), null, "pulse_candidates", "category")) {
                System.out.println("pulse_candidates.category column exists: " + rs.next());
            }

            // 6. Pulse Items
            try (ResultSet rs = stmt.executeQuery("SELECT id, candidate_id, title, topic, placement, publication_status, moderation_status FROM pulse_items ORDER BY id")) {
                System.out.println("\n--- Pulse Items ---");
                while (rs.next()) {
                    System.out.printf("Item %d | Candidate: %d | Topic: %s | Placement: %s | PubStatus: %s | ModStatus: %s%n",
                            rs.getLong("id"), rs.getLong("candidate_id"), rs.getString("topic"),
                            rs.getString("placement"), rs.getString("publication_status"), rs.getString("moderation_status"));
                }
            }

            // 7. General Application Entities Counts
            String[] tables = {"users", "posts", "comments", "music_tracks", "custom_topics", "reports"};
            System.out.println("\n--- Application Entities Counts ---");
            for (String tbl : tables) {
                try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM " + tbl)) {
                    if (rs.next()) System.out.println(tbl + ": " + rs.getLong(1));
                } catch (Exception e) {
                    System.out.println(tbl + ": (table error or does not exist: " + e.getMessage() + ")");
                }
            }
            System.out.println("=== END PRE-MIGRATION SNAPSHOT ===");
        }
    }
}
