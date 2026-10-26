package db.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

@org.junit.jupiter.api.Disabled("Historical disposable validation test")
public class ExecuteV8LocalDatabaseMigrationTest {

    private static final String TARGET_DB_URL = "jdbc:mysql://localhost:3306/mann_ki_aawaj?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";

    @Test
    void executeV8OnMannKiAawaj() throws Exception {
        String dbUser = "root";
        String dbPass = "Root";

        System.out.println("=== EXECUTING CONTROLLED V8 MIGRATION ON mann_ki_aawaj ===");

        // Pre-check: Ensure current version is strictly 7
        try (Connection conn = DriverManager.getConnection(TARGET_DB_URL, dbUser, dbPass);
             Statement stmt = conn.createStatement()) {

            try (ResultSet rs = stmt.executeQuery("SELECT MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history")) {
                assertThat(rs.next()).isTrue();
                long currentVersion = rs.getLong(1);
                System.out.println("Current database Flyway version: " + currentVersion);
                assertThat(currentVersion).as("Database must be at version 7 before applying V8").isEqualTo(7);
            }
        }

        // Execute Flyway Migrate explicitly targeting V8
        Flyway flyway = Flyway.configure()
                .dataSource(TARGET_DB_URL, dbUser, dbPass)
                .locations("classpath:db/migration")
                .target("8")
                .load();

        var result = flyway.migrate();
        System.out.println("Flyway migration completed! Migrations executed: " + result.migrationsExecuted);
        assertThat(result.migrationsExecuted).isEqualTo(1);

        // Post-migration validation
        try (Connection conn = DriverManager.getConnection(TARGET_DB_URL, dbUser, dbPass);
             Statement stmt = conn.createStatement()) {

            // 1. Flyway version is now 8 and successful
            try (ResultSet rs = stmt.executeQuery("SELECT version, description, success FROM flyway_schema_history WHERE version = '8'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("description")).isEqualTo("add pulse candidate category");
                assertThat(rs.getInt("success")).isEqualTo(1);
                System.out.println("Flyway schema history advanced to V8 with success = 1");
            }

            // 2. pulse_candidates category column and index exist
            try (ResultSet rs = conn.getMetaData().getColumns(conn.getCatalog(), null, "pulse_candidates", "category")) {
                assertThat(rs.next()).isTrue();
                System.out.println("Column pulse_candidates.category verified!");
            }

            try (ResultSet rs = conn.getMetaData().getIndexInfo(conn.getCatalog(), null, "pulse_candidates", false, false)) {
                boolean foundIdx = false;
                while (rs.next()) {
                    if ("idx_candidate_category_status".equalsIgnoreCase(rs.getString("INDEX_NAME"))) {
                        foundIdx = true;
                        break;
                    }
                }
                assertThat(foundIdx).isTrue();
                System.out.println("Index idx_candidate_category_status verified!");
            }

            // 3. Candidate Breakdown
            try (ResultSet rs = stmt.executeQuery("SELECT category, count(*) as cnt FROM pulse_candidates GROUP BY category ORDER BY category")) {
                System.out.println("\n--- Post-migration Candidate Breakdown ---");
                long total = 0;
                while (rs.next()) {
                    String cat = rs.getString("category");
                    long cnt = rs.getLong("cnt");
                    total += cnt;
                    System.out.printf("Category: %s | Count: %d%n", cat, cnt);
                    if ("GENERAL_NEWS".equals(cat)) assertThat(cnt).isEqualTo(87);
                    if ("SPORTS".equals(cat)) assertThat(cnt).isEqualTo(60);
                }
                assertThat(total).isEqualTo(147);
                System.out.println("Total candidates verified: 147 (87 GENERAL_NEWS, 60 SPORTS, 0 NULL)");
            }

            // 4. Source mapping
            try (ResultSet rs = stmt.executeQuery("SELECT id, name, category FROM pulse_sources ORDER BY id")) {
                System.out.println("\n--- Post-migration Pulse Sources ---");
                while (rs.next()) {
                    long id = rs.getLong("id");
                    String name = rs.getString("name");
                    String cat = rs.getString("category");
                    System.out.printf("Source %d | Name: %s | Category: %s%n", id, name, cat);
                    if (id == 1) assertThat(cat).isEqualTo("GENERAL_NEWS");
                    if (id == 2) assertThat(cat).isEqualTo("GENERAL_NEWS");
                    if (id == 3) assertThat(cat).isEqualTo("SPORTS");
                }
            }

            // 5. Data integrity verification on other tables
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pulse_items")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isEqualTo(5);
            }
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM users")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isEqualTo(5);
            }
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM posts")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isEqualTo(7);
            }
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM comments")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isEqualTo(45);
            }

            System.out.println("\nALL DATA INTEGRITY CHECKS PASSED!");
            System.out.println("=== V8 MIGRATION SUCCESSFULLY COMPLETED ===");
        }
    }
}
