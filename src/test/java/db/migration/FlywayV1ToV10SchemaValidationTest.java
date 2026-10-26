package db.migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

public class FlywayV1ToV10SchemaValidationTest {

    private static final String MYSQL_BASE_URL = "jdbc:mysql://localhost:3306/?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String SOURCE_DB_NAME = "mann_ki_aawaj";
    private static final String COPY_DB_NAME = "mann_ki_aawaj_server_schema_copy";
    private static final String COPY_DB_URL = "jdbc:mysql://localhost:3306/" + COPY_DB_NAME + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String DB_USER = "root";
    private static final String DB_PASS = "Root";

    @Test
    void validateFlywayV1ToV10OnServerSchemaCopy() throws Exception {
        System.out.println("=== Starting Flyway V1-V10 Validation on Copy of Server DB Schema ===");

        // 1. Recreate clean copy database
        try (Connection conn = DriverManager.getConnection(MYSQL_BASE_URL, DB_USER, DB_PASS);
             Statement stmt = conn.createStatement()) {
            stmt.execute("DROP DATABASE IF EXISTS " + COPY_DB_NAME);
            stmt.execute("CREATE DATABASE " + COPY_DB_NAME + " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci");
            System.out.println("Clean copy database created: " + COPY_DB_NAME);
        }

        // 2. Clone schema structure and flyway_schema_history from server DB
        File tempSchema = File.createTempFile("mka_schema_", ".sql");
        File tempHistory = File.createTempFile("mka_history_", ".sql");
        try {
            int exit1 = new ProcessBuilder("cmd.exe", "/c",
                    "mysqldump -u " + DB_USER + " -p" + DB_PASS + " --no-data " + SOURCE_DB_NAME + " > \"" + tempSchema.getAbsolutePath() + "\" && " +
                    "mysql -u " + DB_USER + " -p" + DB_PASS + " " + COPY_DB_NAME + " < \"" + tempSchema.getAbsolutePath() + "\"")
                    .inheritIO().start().waitFor();
            assertThat(exit1).isEqualTo(0);

            int exit2 = new ProcessBuilder("cmd.exe", "/c",
                    "mysqldump -u " + DB_USER + " -p" + DB_PASS + " " + SOURCE_DB_NAME + " flyway_schema_history > \"" + tempHistory.getAbsolutePath() + "\" && " +
                    "mysql -u " + DB_USER + " -p" + DB_PASS + " " + COPY_DB_NAME + " < \"" + tempHistory.getAbsolutePath() + "\"")
                    .inheritIO().start().waitFor();
            assertThat(exit2).isEqualTo(0);
        } finally {
            tempSchema.delete();
            tempHistory.delete();
        }
        System.out.println("Server DB schema and flyway history successfully cloned to: " + COPY_DB_NAME);

        // 3. Configure Flyway targeting copy database
        Flyway flyway = Flyway.configure()
                .dataSource(COPY_DB_URL, DB_USER, DB_PASS)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();

        // 4. Run flyway.validate() to verify all applied migrations match disk definitions
        flyway.validate();
        System.out.println("flyway.validate() PASSED: All migrations V1-V10 on server schema copy are strictly valid!");

        // 5. Verify records in flyway_schema_history
        try (Connection conn = DriverManager.getConnection(COPY_DB_URL, DB_USER, DB_PASS);
             Statement stmt = conn.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT version, description, success FROM flyway_schema_history WHERE version > '0' ORDER BY CAST(version AS UNSIGNED)")) {

            int count = 0;
            while (rs.next()) {
                count++;
                String version = rs.getString("version");
                String desc = rs.getString("description");
                int success = rs.getInt("success");
                System.out.printf("  [VALIDATED] Migration V%s (%s): success=%d%n", version, desc, success);
                assertThat(success).isEqualTo(1);
            }
            assertThat(count).isEqualTo(10);
            System.out.println("Confirmed: Exactly 10 migrations (V1 through V10) verified and validated on server schema copy!");
        }

        System.out.println("=== Flyway V1-V10 Server Schema Copy Validation Completed Successfully ===");
    }
}
