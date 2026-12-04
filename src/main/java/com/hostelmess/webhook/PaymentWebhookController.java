package com.hostelmess.webhook;

import com.hostelmess.config.DatabaseConfig;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.HexFormat;
import java.util.Map;

/**
 * Payment gateway webhook: POST /api/webhooks/razorpay
 * Verifies X-Razorpay-Signature (HMAC-SHA256) before marking an invoice PAID.
 */
public class PaymentWebhookController {

    public static final String WEBHOOK_PATH = "/api/webhooks/razorpay";
    public static final String SIGNATURE_HEADER = "X-Razorpay-Signature";

    private final String webhookSecret;

    public PaymentWebhookController(String webhookSecret) {
        this.webhookSecret = webhookSecret;
    }

    /**
     * Handles POST /api/webhooks/razorpay.
     *
     * @param headers HTTP headers (must include X-Razorpay-Signature)
     * @param rawBody raw request body used for HMAC verification
     * @param invoiceId invoice / mess bill id to mark PAID
     * @return true when signature is valid and invoice is marked PAID
     */
    public boolean handleRazorpayWebhook(Map<String, String> headers, String rawBody, int invoiceId)
            throws SQLException {
        String signature = headers == null ? null : headers.get(SIGNATURE_HEADER);
        if (signature == null || signature.isBlank()) {
            throw new SecurityException("Missing " + SIGNATURE_HEADER + " header");
        }
        if (!verifyHmacSha256(rawBody, signature)) {
            throw new SecurityException("Invalid " + SIGNATURE_HEADER + " HMAC-SHA256 signature");
        }
        return markInvoicePaid(invoiceId);
    }

    private boolean verifyHmacSha256(String payload, String providedSignature) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(webhookSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
            String expected = HexFormat.of().formatHex(digest);
            return constantTimeEquals(expected, providedSignature.trim().toLowerCase());
        } catch (Exception e) {
            throw new IllegalStateException("HMAC-SHA256 verification failed", e);
        }
    }

    private boolean markInvoicePaid(int invoiceId) throws SQLException {
        String sql = """
            UPDATE mess_bills
               SET status = 'PAID',
                   payment_date = COALESCE(payment_date, CURRENT_DATE)
             WHERE bill_id = ?
            """;
        try (Connection conn = DatabaseConfig.getDataSource().getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, invoiceId);
            return ps.executeUpdate() == 1;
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
}
