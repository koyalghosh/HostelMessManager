package com.hostelmess.security;

import com.hostelmess.config.DatabaseConfig;
import org.mindrot.jbcrypt.BCrypt;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.Optional;

/**
 * Security / Auth filter: JWT Bearer validation, login lockout, and bcrypt hashing.
 */
public class AuthFilter {

    /** Account locks after this many consecutive failed login attempts. */
    public static final int MAX_LOGIN_ATTEMPTS = 5;

    /** Lock duration after max failed attempts. */
    public static final int LOCK_DURATION_MINUTES = 30;

    private static final String JWT_HMAC_ALG = "HmacSHA256";
    private final byte[] jwtSecret;

    public AuthFilter(String jwtSecret) {
        this.jwtSecret = jwtSecret.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Validates an Authorization header of the form: Bearer &lt;jwt&gt;.
     * Returns the subject (username) when the token signature and expiry are valid.
     */
    public Optional<String> validateBearerToken(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return Optional.empty();
        }
        String token = authorizationHeader.substring("Bearer ".length()).trim();
        String[] parts = token.split("\\.");
        if (parts.length != 3) {
            return Optional.empty();
        }
        String signingInput = parts[0] + "." + parts[1];
        String expectedSig = hmacBase64Url(signingInput);
        if (!constantTimeEquals(expectedSig, parts[2])) {
            return Optional.empty();
        }
        String payloadJson = new String(Base64.getUrlDecoder().decode(parts[1]), StandardCharsets.UTF_8);
        long exp = extractClaimLong(payloadJson, "exp");
        if (exp > 0 && Instant.now().getEpochSecond() > exp) {
            return Optional.empty();
        }
        String sub = extractClaimString(payloadJson, "sub");
        return Optional.ofNullable(sub);
    }

    /**
     * Authenticates with bcrypt password verification.
     * Locks the account for 30 minutes after MAX_LOGIN_ATTEMPTS (5) consecutive failures.
     */
    public boolean authenticate(String username, String plainPassword) throws SQLException {
        String selectSql = """
            SELECT admin_id, password_hash, failed_login_attempts, locked_until, is_active
              FROM admin_users
             WHERE username = ?
            """;

        try (Connection conn = DatabaseConfig.getDataSource().getConnection();
             PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next() || !rs.getBoolean("is_active")) {
                    return false;
                }
                int adminId = rs.getInt("admin_id");
                String hash = rs.getString("password_hash");
                int failed = rs.getInt("failed_login_attempts");
                Timestamp lockedUntil = rs.getTimestamp("locked_until");

                if (lockedUntil != null && lockedUntil.toInstant().isAfter(Instant.now())) {
                    return false;
                }

                // bcrypt password hashing verification
                if (BCrypt.checkpw(plainPassword, hash)) {
                    resetFailedAttempts(conn, adminId);
                    return true;
                }

                int nextFailed = failed + 1;
                Timestamp newLock = null;
                if (nextFailed >= MAX_LOGIN_ATTEMPTS) {
                    // Lock account for 30 minutes after 5 consecutive failures.
                    newLock = Timestamp.from(Instant.now().plus(LOCK_DURATION_MINUTES, ChronoUnit.MINUTES));
                }
                recordFailedAttempt(conn, adminId, nextFailed, newLock);
                return false;
            }
        }
    }

    /** Hashes a password with bcrypt for storage. */
    public static String hashPassword(String plainPassword) {
        return BCrypt.hashpw(plainPassword, BCrypt.gensalt(12));
    }

    private void resetFailedAttempts(Connection conn, int adminId) throws SQLException {
        String sql = """
            UPDATE admin_users
               SET failed_login_attempts = 0, locked_until = NULL
             WHERE admin_id = ?
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, adminId);
            ps.executeUpdate();
        }
    }

    private void recordFailedAttempt(Connection conn, int adminId, int attempts, Timestamp lockedUntil)
            throws SQLException {
        String sql = """
            UPDATE admin_users
               SET failed_login_attempts = ?, locked_until = ?
             WHERE admin_id = ?
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, attempts);
            ps.setTimestamp(2, lockedUntil);
            ps.setInt(3, adminId);
            ps.executeUpdate();
        }
    }

    private String hmacBase64Url(String data) {
        try {
            Mac mac = Mac.getInstance(JWT_HMAC_ALG);
            mac.init(new SecretKeySpec(jwtSecret, JWT_HMAC_ALG));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("JWT HMAC failure", e);
        }
    }

    private static boolean constantTimeEquals(String a, String b) {
        if (a == null || b == null || a.length() != b.length()) {
            return false;
        }
        int result = 0;
        for (int i = 0; i < a.length(); i++) {
            result |= a.charAt(i) ^ b.charAt(i);
        }
        return result == 0;
    }

    private static long extractClaimLong(String json, String claim) {
        String marker = "\"" + claim + "\":";
        int idx = json.indexOf(marker);
        if (idx < 0) {
            return -1;
        }
        int start = idx + marker.length();
        int end = start;
        while (end < json.length() && Character.isDigit(json.charAt(end))) {
            end++;
        }
        return Long.parseLong(json.substring(start, end));
    }

    private static String extractClaimString(String json, String claim) {
        String marker = "\"" + claim + "\":\"";
        int idx = json.indexOf(marker);
        if (idx < 0) {
            return null;
        }
        int start = idx + marker.length();
        int end = json.indexOf('"', start);
        return end < 0 ? null : json.substring(start, end);
    }
}
