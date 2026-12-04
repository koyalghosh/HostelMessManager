package com.hostelmess.service;

import com.hostelmess.config.DatabaseConfig;
import com.hostelmess.integration.SmsNotificationClient;
import com.hostelmess.security.AuditLogger;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Monthly mess billing: base fee, leave rebate, and late-payment fine rules.
 */
public class MessBillingService {

    /** Base mess fee is 4,500 INR per month. */
    public static final BigDecimal BASE_MESS_FEE = new BigDecimal("4500.00");

    /** Rebate of 120 INR per leave day applies only when leave_days >= 5. */
    public static final int MIN_LEAVE_DAYS_FOR_REBATE = 5;
    public static final BigDecimal REBATE_PER_LEAVE_DAY = new BigDecimal("120.00");

    /** Late fine: flat 250 INR + 15 INR per overdue day, capped at 1,000 INR. */
    public static final BigDecimal LATE_FINE_FLAT = new BigDecimal("250.00");
    public static final BigDecimal LATE_FINE_PER_DAY = new BigDecimal("15.00");
    public static final BigDecimal LATE_FINE_MAX = new BigDecimal("1000.00");

    private final AuditLogger auditLogger;
    private final SmsNotificationClient smsClient;

    public MessBillingService(AuditLogger auditLogger, SmsNotificationClient smsClient) {
        this.auditLogger = auditLogger;
        this.smsClient = smsClient;
    }

    /**
     * Leaves &lt; 5 days get 0 rebate.
     * Leaves &gt;= 5 days: deduct 120 INR per leave day from the monthly bill.
     */
    public BigDecimal calculateLeaveRebate(int leaveDays) {
        if (leaveDays < MIN_LEAVE_DAYS_FOR_REBATE) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return REBATE_PER_LEAVE_DAY
                .multiply(BigDecimal.valueOf(leaveDays))
                .setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * If payment_date &gt; due_date, apply flat 250 INR + 15 INR/day overdue,
     * capped at a maximum fine of 1,000 INR. Otherwise fine is 0.
     */
    public BigDecimal calculateLateFine(LocalDate dueDate, LocalDate paymentDate) {
        if (paymentDate == null || !paymentDate.isAfter(dueDate)) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        long daysOverdue = ChronoUnit.DAYS.between(dueDate, paymentDate);
        BigDecimal fine = LATE_FINE_FLAT.add(
                LATE_FINE_PER_DAY.multiply(BigDecimal.valueOf(daysOverdue)));
        if (fine.compareTo(LATE_FINE_MAX) > 0) {
            fine = LATE_FINE_MAX;
        }
        return fine.setScale(2, RoundingMode.HALF_UP);
    }

    public int generateMonthlyBill(int studentId, LocalDate billingMonth, int leaveDays,
                                   LocalDate dueDate, String studentPhone) throws SQLException {
        BigDecimal rebate = calculateLeaveRebate(leaveDays);
        BigDecimal total = BASE_MESS_FEE.subtract(rebate).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);

        String sql = """
            INSERT INTO mess_bills
                (student_id, billing_month, base_fee, leave_days, rebate_amount,
                 late_fine, total_amount, due_date, status)
            VALUES (?, ?, ?, ?, ?, 0.00, ?, ?, 'UNPAID')
            RETURNING bill_id
            """;

        int billId;
        try (Connection conn = DatabaseConfig.getDataSource().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, studentId);
            ps.setDate(2, Date.valueOf(billingMonth.withDayOfMonth(1)));
            ps.setBigDecimal(3, BASE_MESS_FEE);
            ps.setInt(4, leaveDays);
            ps.setBigDecimal(5, rebate);
            ps.setBigDecimal(6, total);
            ps.setDate(7, Date.valueOf(dueDate));
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Failed to create mess bill");
                }
                billId = rs.getInt(1);
            }
        }

        // Notify student when a monthly bill is generated.
        smsClient.sendBillGeneratedSms(studentPhone, billId, total);
        return billId;
    }

    public void applyBillAdjustment(int billId, BigDecimal adjustmentAmount, String reason, int adminId)
            throws SQLException {
        try (Connection conn = DatabaseConfig.getDataSource().getConnection()) {
            conn.setAutoCommit(false);
            try {
                String sql = """
                    UPDATE mess_bills
                       SET total_amount = total_amount + ?
                     WHERE bill_id = ?
                    """;
                try (PreparedStatement ps = conn.prepareStatement(sql)) {
                    ps.setBigDecimal(1, adjustmentAmount);
                    ps.setInt(2, billId);
                    if (ps.executeUpdate() == 0) {
                        throw new SQLException("Bill not found: " + billId);
                    }
                }
                auditLogger.logBillAdjustment(conn, billId, adjustmentAmount, reason, adminId);
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(true);
            }
        }
    }

    public BigDecimal finalizePaymentFine(int billId, LocalDate paymentDate) throws SQLException {
        String selectSql = "SELECT due_date FROM mess_bills WHERE bill_id = ?";
        LocalDate dueDate;
        try (Connection conn = DatabaseConfig.getDataSource().getConnection();
             PreparedStatement ps = conn.prepareStatement(selectSql)) {
            ps.setInt(1, billId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    throw new SQLException("Bill not found: " + billId);
                }
                dueDate = rs.getDate("due_date").toLocalDate();
            }
        }

        BigDecimal fine = calculateLateFine(dueDate, paymentDate);

        String updateSql = """
            UPDATE mess_bills
               SET late_fine = ?,
                   total_amount = total_amount + ?,
                   payment_date = ?
             WHERE bill_id = ?
            """;
        try (Connection conn = DatabaseConfig.getDataSource().getConnection();
             PreparedStatement ps = conn.prepareStatement(updateSql)) {
            ps.setBigDecimal(1, fine);
            ps.setBigDecimal(2, fine);
            ps.setDate(3, Date.valueOf(paymentDate));
            ps.setInt(4, billId);
            ps.executeUpdate();
        }
        return fine;
    }
}
