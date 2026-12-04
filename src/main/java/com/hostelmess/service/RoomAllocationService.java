package com.hostelmess.service;

import com.hostelmess.config.DatabaseConfig;
import com.hostelmess.security.AuditLogger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Allocates a student to a hostel room only when capacity and fee clearance allow it.
 * Occupancy counters are maintained exclusively by SQL trigger trg_update_room_occupancy —
 * this service never updates rooms.current_occupancy directly.
 */
public class RoomAllocationService {

    private final AuditLogger auditLogger;

    public RoomAllocationService(AuditLogger auditLogger) {
        this.auditLogger = auditLogger;
    }

    public int allocateRoom(int studentId, int roomId, int adminId)
            throws RoomFullException, FeePendingException, SQLException {

        try (Connection conn = DatabaseConfig.getDataSource().getConnection()) {
            conn.setAutoCommit(false);
            try {
                assertFeeClearancePaid(conn, studentId);
                assertRoomHasCapacity(conn, roomId);

                // Insert only — current_occupancy is updated by trg_update_room_occupancy.
                String insertSql = """
                    INSERT INTO room_allocations (student_id, room_id, allocated_by_admin, is_active)
                    VALUES (?, ?, ?, TRUE)
                    RETURNING allocation_id
                    """;
                int allocationId;
                try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                    ps.setInt(1, studentId);
                    ps.setInt(2, roomId);
                    ps.setInt(3, adminId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            throw new SQLException("Failed to create room allocation");
                        }
                        allocationId = rs.getInt(1);
                    }
                }

                auditLogger.logRoomTransfer(conn, studentId, null, roomId, adminId);
                conn.commit();
                return allocationId;
            } catch (Exception e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public void transferRoom(int studentId, int fromRoomId, int toRoomId, int adminId)
            throws RoomFullException, FeePendingException, SQLException {

        try (Connection conn = DatabaseConfig.getDataSource().getConnection()) {
            conn.setAutoCommit(false);
            try {
                assertFeeClearancePaid(conn, studentId);
                assertRoomHasCapacity(conn, toRoomId);

                // Soft-release old allocation then insert new one.
                // DELETE of active row (or physical delete) lets the trigger decrement occupancy.
                String releaseSql = """
                    DELETE FROM room_allocations
                     WHERE student_id = ? AND room_id = ? AND is_active = TRUE
                    """;
                try (PreparedStatement ps = conn.prepareStatement(releaseSql)) {
                    ps.setInt(1, studentId);
                    ps.setInt(2, fromRoomId);
                    ps.executeUpdate();
                }

                String insertSql = """
                    INSERT INTO room_allocations (student_id, room_id, allocated_by_admin, is_active)
                    VALUES (?, ?, ?, TRUE)
                    """;
                try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                    ps.setInt(1, studentId);
                    ps.setInt(2, toRoomId);
                    ps.setInt(3, adminId);
                    ps.executeUpdate();
                }

                auditLogger.logRoomTransfer(conn, studentId, fromRoomId, toRoomId, adminId);
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    private void assertFeeClearancePaid(Connection conn, int studentId)
            throws FeePendingException, SQLException {
        String sql = "SELECT fee_clearance_status FROM students WHERE student_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, studentId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Student not found: " + studentId);
                }
                String status = rs.getString("fee_clearance_status");
                if (!"PAID".equals(status)) {
                    throw new FeePendingException(
                            "Student " + studentId + " fee_clearance_status=" + status
                                    + "; allocation requires PAID");
                }
            }
        }
    }

    private void assertRoomHasCapacity(Connection conn, int roomId)
            throws RoomFullException, SQLException {
        String sql = "SELECT current_occupancy, max_capacity FROM rooms WHERE room_id = ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Room not found: " + roomId);
                }
                int current = rs.getInt("current_occupancy");
                int max = rs.getInt("max_capacity");
                // Allocate ONLY if current_occupancy < max_capacity
                if (current >= max) {
                    throw new RoomFullException(
                            "Room " + roomId + " is full (" + current + "/" + max + ")");
                }
            }
        }
    }

    public static class RoomFullException extends Exception {
        public RoomFullException(String message) {
            super(message);
        }
    }

    public static class FeePendingException extends Exception {
        public FeePendingException(String message) {
            super(message);
        }
    }
}
