package com.hostelmess.security;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;

/**
 * Persists every room transfer and bill adjustment to the audit_trail table
 * with timestamp and admin ID.
 */
public class AuditLogger {

    public void logRoomTransfer(Connection conn, int studentId, Integer fromRoomId,
                                int toRoomId, int adminId) throws SQLException {
        String details = "ROOM_TRANSFER student=" + studentId
                + " fromRoom=" + (fromRoomId == null ? "NEW" : fromRoomId)
                + " toRoom=" + toRoomId;
        insert(conn, "ROOM_TRANSFER", "room_allocations", studentId, details, adminId);
    }

    public void logBillAdjustment(Connection conn, int billId, BigDecimal adjustmentAmount,
                                  String reason, int adminId) throws SQLException {
        String details = "BILL_ADJUSTMENT bill=" + billId
                + " amount=" + adjustmentAmount
                + " reason=" + reason;
        insert(conn, "BILL_ADJUSTMENT", "mess_bills", billId, details, adminId);
    }

    private void insert(Connection conn, String eventType, String entityType,
                        Integer entityId, String details, int adminId) throws SQLException {
        String sql = """
            INSERT INTO audit_trail (event_type, entity_type, entity_id, details, admin_id, created_at)
            VALUES (?, ?, ?, ?, ?, ?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventType);
            ps.setString(2, entityType);
            if (entityId == null) {
                ps.setObject(3, null);
            } else {
                ps.setInt(3, entityId);
            }
            ps.setString(4, details);
            ps.setInt(5, adminId);
            ps.setTimestamp(6, Timestamp.from(Instant.now()));
            ps.executeUpdate();
        }
    }
}
