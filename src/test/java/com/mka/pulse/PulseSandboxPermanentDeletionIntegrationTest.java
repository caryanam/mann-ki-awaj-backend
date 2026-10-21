package com.mka.pulse;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.*;

import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("PulseSandboxPermanentDeletionIntegrationTest - Isolated Database Deletion & Relationship Safety")
public class PulseSandboxPermanentDeletionIntegrationTest {

    private static final String SANDBOX_DB_URL = "jdbc:mysql://localhost:3306/mann_ki_pulse_sandbox?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String DB_USER = "root";
    private static final String DB_PASS = "Root";

    private Connection connection;

    private Long testUserId;
    private Long targetPulseItemId;
    private Long retainedPulseItemId;
    private Long parentCommentId;
    private Long childCommentId;
    private Long userTakePostId;
    private Long unrelatedPostId;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(SANDBOX_DB_URL, DB_USER, DB_PASS);
        connection.setAutoCommit(false);

        // Prove beyond doubt which database is active
        try (Statement stmt = connection.createStatement();
             ResultSet rs = stmt.executeQuery("SELECT DATABASE()")) {
            assertThat(rs.next()).isTrue();
            String currentDb = rs.getString(1);
            assertThat(currentDb)
                    .as("SAFETY CHECK: Must execute ONLY against mann_ki_pulse_sandbox")
                    .isEqualTo("mann_ki_pulse_sandbox");
            System.out.println("Verified connected database: " + currentDb);
        }

        // Setup test user
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO users (email, full_name, password, role, active, deleted, email_verified, mobile_verified, created_at) " +
                        "VALUES (?, ?, ?, 'USER', 1, 0, 1, 0, NOW())", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "sandbox_test_user_" + System.currentTimeMillis() + "@awaaj.in");
            ps.setString(2, "Sandbox Test User");
            ps.setString(3, "secret_hash");
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                testUserId = rs.getLong(1);
            }
        }

        // Setup target pulse item to delete
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO pulse_items (title, summary, topic, publication_status, placement, moderation_status, published_at, created_at, comment_count, take_count, like_count) " +
                        "VALUES (?, ?, ?, 'PUBLISHED', 'FEATURED_PULSE', 'VISIBLE', NOW(), NOW(), 2, 1, 1)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "[SANDBOX_TEST] Target News To Delete");
            ps.setString(2, "Target news summary");
            ps.setString(3, "ENTERTAINMENT");
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                targetPulseItemId = rs.getLong(1);
            }
        }

        // Setup retained pulse item that must survive
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO pulse_items (title, summary, topic, publication_status, placement, moderation_status, published_at, created_at, comment_count, take_count, like_count) " +
                        "VALUES (?, ?, ?, 'PUBLISHED', 'NORMAL_FEED', 'VISIBLE', NOW(), NOW(), 0, 0, 0)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "[SANDBOX_TEST] Retained News That Must Survive");
            ps.setString(2, "Retained news summary");
            ps.setString(3, "TECHNOLOGY");
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                retainedPulseItemId = rs.getLong(1);
            }
        }

        // Setup top-level comment on target item
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO comments (pulse_item_id, user_id, author_avatar, like_count, original_content, original_language, status, created_at) " +
                        "VALUES (?, ?, 'default_avatar.png', 0, ?, 'en', 'ACTIVE', NOW(6))", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, targetPulseItemId);
            ps.setLong(2, testUserId);
            ps.setString(3, "Top level comment on target news");
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                parentCommentId = rs.getLong(1);
            }
        }

        // Setup child comment (nested reply) referencing parent comment
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO comments (pulse_item_id, user_id, parent_comment_id, author_avatar, like_count, original_content, original_language, status, created_at) " +
                        "VALUES (?, ?, ?, 'default_avatar.png', 0, ?, 'en', 'ACTIVE', NOW(6))", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, targetPulseItemId);
            ps.setLong(2, testUserId);
            ps.setLong(3, parentCommentId);
            ps.setString(4, "Nested reply comment");
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                childCommentId = rs.getLong(1);
            }
        }

        // Setup comment like on parent comment
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO comment_likes (comment_id, user_id, created_at) VALUES (?, ?, NOW(6))")) {
            ps.setLong(1, parentCommentId);
            ps.setLong(2, testUserId);
            ps.executeUpdate();
        }

        // Setup comment reaction on child comment
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO comment_reactions (comment_id, user_id, reaction_type, created_at) VALUES (?, ?, 'AGREE', NOW(6))")) {
            ps.setLong(1, childCommentId);
            ps.setLong(2, testUserId);
            ps.executeUpdate();
        }

        // Setup pulse reaction on target item
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO pulse_reactions (pulse_item_id, user_id, reaction_type, created_at) VALUES (?, ?, 'LIKE', NOW())")) {
            ps.setLong(1, targetPulseItemId);
            ps.setLong(2, testUserId);
            ps.executeUpdate();
        }

        // Setup user take (Post linked to target item)
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO posts (user_id, pulse_item_id, author_avatar, comment_count, like_count, original_content, original_language, status, title, topic, type, created_at) " +
                        "VALUES (?, ?, 'default_avatar.png', 0, 0, ?, 'en', 'ACTIVE', ?, 'ENTERTAINMENT', 'TEXT', NOW(6))", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, testUserId);
            ps.setLong(2, targetPulseItemId);
            ps.setString(3, "This is an important user community opinion.");
            ps.setString(4, "User take on target news");
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                userTakePostId = rs.getLong(1);
            }
        }

        // Setup unrelated post (not linked to any pulse item)
        try (PreparedStatement ps = connection.prepareStatement(
                "INSERT INTO posts (user_id, author_avatar, comment_count, like_count, original_content, original_language, status, title, topic, type, created_at) " +
                        "VALUES (?, 'default_avatar.png', 0, 0, ?, 'en', 'ACTIVE', ?, 'GENERAL', 'TEXT', NOW(6))", Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, testUserId);
            ps.setString(2, "Should remain completely untouched.");
            ps.setString(3, "Unrelated community post");
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                unrelatedPostId = rs.getLong(1);
            }
        }

        connection.commit();
    }

    @AfterEach
    void tearDown() throws Exception {
        if (connection != null && !connection.isClosed()) {
            try (Statement stmt = connection.createStatement()) {
                stmt.executeUpdate("DELETE FROM pulse_audit_logs WHERE details LIKE '%[SANDBOX_TEST]%'");
                stmt.executeUpdate("DELETE FROM pulse_reactions WHERE pulse_item_id IN (" + targetPulseItemId + ", " + retainedPulseItemId + ")");
                stmt.executeUpdate("DELETE FROM comment_likes WHERE user_id = " + testUserId);
                stmt.executeUpdate("DELETE FROM comment_reactions WHERE user_id = " + testUserId);
                stmt.executeUpdate("DELETE FROM comments WHERE user_id = " + testUserId);
                stmt.executeUpdate("DELETE FROM posts WHERE user_id = " + testUserId);
                stmt.executeUpdate("DELETE FROM pulse_items WHERE id IN (" + targetPulseItemId + ", " + retainedPulseItemId + ")");
                stmt.executeUpdate("DELETE FROM users WHERE id = " + testUserId);
                connection.commit();
            } finally {
                connection.close();
            }
        }
    }

    @Test
    @DisplayName("Verify transactional deletion: Pulse item removed, takes detached, comments purged, audit saved, unrelated data untouched")
    void testPermanentDeletionInSandboxDatabase() throws Exception {
        // Step 1: Execute the exact multi-table safe deletion workflow in a single transaction
        try {
            // A. Create terminal audit record with pulse_item_id = null so it survives deletion
            try (PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO pulse_audit_logs (pulse_item_id, admin_email, action, details, created_at) " +
                            "VALUES (NULL, 'admin@awaaj.in', 'PERMANENT_DELETE', ?, NOW())")) {
                ps.setString(1, "Permanently deleted PulseItem #" + targetPulseItemId + ": '[SANDBOX_TEST] Target News To Delete' (topic=ENTERTAINMENT, comments=2, takes=1, reactions=1). Reason: Sandbox integration test");
                ps.executeUpdate();
            }

            // B. Detach user takes so user posts survive
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE posts SET pulse_item_id = NULL WHERE pulse_item_id = ?")) {
                ps.setLong(1, targetPulseItemId);
                int detached = ps.executeUpdate();
                assertThat(detached).isEqualTo(1);
            }

            // C. Delete comment likes and reactions
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE cl FROM comment_likes cl INNER JOIN comments c ON cl.comment_id = c.id WHERE c.pulse_item_id = ?")) {
                ps.setLong(1, targetPulseItemId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE cr FROM comment_reactions cr INNER JOIN comments c ON cr.comment_id = c.id WHERE c.pulse_item_id = ?")) {
                ps.setLong(1, targetPulseItemId);
                ps.executeUpdate();
            }

            // D. Break parent-child cycle in comments before deletion
            try (PreparedStatement ps = connection.prepareStatement(
                    "UPDATE comments SET parent_comment_id = NULL WHERE pulse_item_id = ?")) {
                ps.setLong(1, targetPulseItemId);
                ps.executeUpdate();
            }

            // E. Delete comments
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM comments WHERE pulse_item_id = ?")) {
                ps.setLong(1, targetPulseItemId);
                int deletedComments = ps.executeUpdate();
                assertThat(deletedComments).isEqualTo(2);
            }

            // F. Delete pulse reactions
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM pulse_reactions WHERE pulse_item_id = ?")) {
                ps.setLong(1, targetPulseItemId);
                ps.executeUpdate();
            }

            // G. Physically delete target pulse item
            try (PreparedStatement ps = connection.prepareStatement(
                    "DELETE FROM pulse_items WHERE id = ?")) {
                ps.setLong(1, targetPulseItemId);
                int deletedItems = ps.executeUpdate();
                assertThat(deletedItems).isEqualTo(1);
            }

            connection.commit();
        } catch (Exception e) {
            connection.rollback();
            throw e;
        }

        // Step 2: Verification of Database Invariants
        try (Statement stmt = connection.createStatement()) {
            // Invariant 1: Target pulse item is physically gone
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM pulse_items WHERE id = " + targetPulseItemId)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).as("Target PulseItem must be physically deleted").isEqualTo(0);
            }

            // Invariant 2: Retained pulse item is 100% untouched
            try (ResultSet rs = stmt.executeQuery("SELECT count(*), publication_status, placement FROM pulse_items WHERE id = " + retainedPulseItemId + " GROUP BY publication_status, placement")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
                assertThat(rs.getString("publication_status")).isEqualTo("PUBLISHED");
                assertThat(rs.getString("placement")).isEqualTo("NORMAL_FEED");
            }

            // Invariant 3: Comments on target item are deleted
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM comments WHERE pulse_item_id = " + targetPulseItemId)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).as("Discussion comments must be deleted").isEqualTo(0);
            }

            // Invariant 4: Comment likes & reactions on target item are purged
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM comment_likes WHERE comment_id IN (" + parentCommentId + ", " + childCommentId + ")")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(0);
            }
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM comment_reactions WHERE comment_id IN (" + parentCommentId + ", " + childCommentId + ")")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(0);
            }

            // Invariant 5: User take survived and is detached
            try (ResultSet rs = stmt.executeQuery("SELECT id, pulse_item_id, title FROM posts WHERE id = " + userTakePostId)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getLong("id")).isEqualTo(userTakePostId);
                assertThat(rs.getObject("pulse_item_id")).as("User take post must have pulse_item_id set to NULL").isNull();
                assertThat(rs.getString("title")).isEqualTo("User take on target news");
            }

            // Invariant 6: Unrelated post survived
            try (ResultSet rs = stmt.executeQuery("SELECT count(*) FROM posts WHERE id = " + unrelatedPostId)) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getInt(1)).isEqualTo(1);
            }

            // Invariant 7: Audit log row exists with snapshot and NULL pulse_item_id
            try (ResultSet rs = stmt.executeQuery("SELECT action, pulse_item_id, details FROM pulse_audit_logs WHERE details LIKE '%[SANDBOX_TEST] Target News To Delete%'")) {
                assertThat(rs.next()).isTrue();
                assertThat(rs.getString("action")).isEqualTo("PERMANENT_DELETE");
                assertThat(rs.getObject("pulse_item_id")).isNull();
                assertThat(rs.getString("details")).contains("Reason: Sandbox integration test");
            }
        }
    }
}
