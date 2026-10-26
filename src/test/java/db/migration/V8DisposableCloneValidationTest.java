package db.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

@org.junit.jupiter.api.Disabled("Historical disposable validation test")
public class V8DisposableCloneValidationTest {

    private static final String CLONE_DB_URL = "jdbc:mysql://localhost:3306/mann_ki_disposable_clone?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String PROD_DB_URL = "jdbc:mysql://localhost:3306/mann_ki_aawaj?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";

    @Test
    void testV8MigrationOnRealDatabaseClone() throws Exception {
        String dbUser = "root";
        String dbPass = "Root";

        System.out.println("--- Starting V8 Migration Test on Fresh Disposable Clone (147 Real Candidates) ---");

        // Step 1: Pre-migration sanity check on Clone
        try (Connection conn = DriverManager.getConnection(CLONE_DB_URL, dbUser, dbPass)) {
            // Verify category column does NOT exist yet on clone candidates
            try (ResultSet rs = conn.getMetaData().getColumns(conn.getCatalog(), null, "pulse_candidates", "category")) {
                assertThat(rs.next()).as("Category column should not exist prior to V8 migration").isFalse();
            }

            // Verify count of real candidates
            try (ResultSet rs = conn.createStatement().executeQuery("SELECT count(*) FROM pulse_candidates")) {
                assertThat(rs.next()).isTrue();
                long totalCandidates = rs.getLong(1);
                assertThat(totalCandidates).isEqualTo(147);
                System.out.println("Verified clone pre-migration candidates count: " + totalCandidates);
            }

            // Verify sources
            try (ResultSet rs = conn.createStatement().executeQuery("SELECT id, name, category, feed_url FROM pulse_sources")) {
                while (rs.next()) {
                    System.out.println("Pre-migration source " + rs.getLong("id") + ": " + rs.getString("name") + " (" + rs.getString("category") + ")");
                }
            }
        }

        // Step 2: Execute Flyway Migration on the Clone
        Flyway flyway = Flyway.configure()
                .dataSource(CLONE_DB_URL, dbUser, dbPass)
                .locations("classpath:db/migration")
                .load();

        var result = flyway.migrate();
        System.out.println("Flyway migrations executed on clone: " + result.migrationsExecuted);
        assertThat(result.migrationsExecuted).isGreaterThanOrEqualTo(1);

        // Step 3: Validate V8 Migration Results on Clone
        try (Connection conn = DriverManager.getConnection(CLONE_DB_URL, dbUser, dbPass)) {
            // 1. Verify V8 recorded in flyway_schema_history
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT version, description, success FROM flyway_schema_history WHERE version = '8'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("description")).isEqualTo("add pulse candidate category");
                assertThat(rs.getInt("success")).isEqualTo(1);
                System.out.println("V8 recorded as SUCCESS in flyway_schema_history!");
            }

            // 2. Verify pulse_candidates category column and index
            try (ResultSet rs = conn.getMetaData().getColumns(conn.getCatalog(), null, "pulse_candidates", "category")) {
                assertThat(rs.next()).as("pulse_candidates.category column should exist").isTrue();
                assertThat(rs.getString("TYPE_NAME")).isEqualTo("VARCHAR");
            }

            try (ResultSet rs = conn.getMetaData().getIndexInfo(conn.getCatalog(), null, "pulse_candidates", false, false)) {
                boolean foundIdx = false;
                while (rs.next()) {
                    if ("idx_candidate_category_status".equalsIgnoreCase(rs.getString("INDEX_NAME"))) {
                        foundIdx = true;
                        break;
                    }
                }
                assertThat(foundIdx).as("idx_candidate_category_status index should exist").isTrue();
                System.out.println("Index idx_candidate_category_status verified!");
            }

            // 3. Verify Source category normalization
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT id, name, category FROM pulse_sources ORDER BY id")) {
                while (rs.next()) {
                    long id = rs.getLong("id");
                    String name = rs.getString("name");
                    String cat = rs.getString("category");
                    System.out.println("Post-migration Source " + id + ": " + name + " -> " + cat);
                    if (id == 1) assertThat(cat).isEqualTo("GENERAL_NEWS");
                    if (id == 2) assertThat(cat).isEqualTo("GENERAL_NEWS");
                    if (id == 3) assertThat(cat).isEqualTo("SPORTS"); // The Hindu - Cricket mapped to SPORTS
                }
            }

            // 4. Verify Candidates backfill and category counts
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT category, count(*) as cnt FROM pulse_candidates GROUP BY category")) {
                long totalCounted = 0;
                while (rs.next()) {
                    String cat = rs.getString("category");
                    long cnt = rs.getLong("cnt");
                    totalCounted += cnt;
                    System.out.println("Candidate Category breakdown: " + cat + " = " + cnt);
                    assertThat(cat).isIn("GENERAL_NEWS", "SPORTS", "ENTERTAINMENT", "TECHNOLOGY");
                }
                assertThat(totalCounted).isEqualTo(147);
                System.out.println("All 147 candidates successfully classified!");
            }

            // Specifically verify The Hindu - Cricket candidates (Source 3, 60 candidates)
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pulse_candidates WHERE source_id = 3 AND category = 'SPORTS'")) {
                assertThat(rs.next()).isTrue();
                long cricketSportsCount = rs.getLong(1);
                assertThat(cricketSportsCount).isEqualTo(60);
                System.out.println("Verified all 60 Cricket candidates mapped accurately to SPORTS!");
            }

            // Specifically verify Sources 1 & 2 candidates (87 candidates mapped to GENERAL_NEWS)
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pulse_candidates WHERE source_id IN (1, 2) AND category = 'GENERAL_NEWS'")) {
                assertThat(rs.next()).isTrue();
                long generalNewsCount = rs.getLong(1);
                assertThat(generalNewsCount).isEqualTo(87);
                System.out.println("Verified all 87 World/National news candidates mapped to GENERAL_NEWS!");
            }

            // Verify no null or blank categories exist
            try (Statement stmt = conn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pulse_candidates WHERE category IS NULL OR TRIM(category) = ''")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isEqualTo(0);
                System.out.println("Verified 0 NULL or empty categories!");
            }
        }

        // Step 4: CRITICAL ISOLATION CHECK - Original Production DB mann_ki_aawaj must remain 100% UNTOUCHED
        try (Connection prodConn = DriverManager.getConnection(PROD_DB_URL, dbUser, dbPass)) {
            // Check that original pulse_candidates DOES NOT have category column
            try (ResultSet rs = prodConn.getMetaData().getColumns(prodConn.getCatalog(), null, "pulse_candidates", "category")) {
                assertThat(rs.next()).as("Production DB pulse_candidates.category MUST NOT exist yet").isFalse();
            }

            // Check original counts
            try (Statement stmt = prodConn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pulse_candidates")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isEqualTo(147);
            }

            try (Statement stmt = prodConn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pulse_sources WHERE category = 'GENERAL'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isEqualTo(3); // Still old 'GENERAL' in production
            }

            try (Statement stmt = prodConn.createStatement();
                 ResultSet rs = stmt.executeQuery("SELECT MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong(1)).isEqualTo(7); // Production flyway remains at V7
            }

            System.out.println("CONFIRMED: Production database mann_ki_aawaj is 100% UNTOUCHED!");
        }
    }
}
