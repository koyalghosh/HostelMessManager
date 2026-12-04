package com.hostelmess.integration;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

/**
 * SMS notification gateway via MSG91 Flow API.
 * Called when a monthly mess bill is generated.
 */
public class SmsNotificationClient {

    /** External REST endpoint for SMS delivery. */
    public static final String MSG91_FLOW_URL = "https://api.msg91.com/api/v5/flow/";

    private final HttpClient httpClient;
    private final String authKey;
    private final String flowId;
    private final String senderId;

    public SmsNotificationClient(String authKey, String flowId, String senderId) {
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
        this.authKey = authKey;
        this.flowId = flowId;
        this.senderId = senderId;
    }

    /**
     * Sends an SMS via java.net.http.HttpClient to the MSG91 Flow endpoint
     * when a monthly bill is generated.
     */
    public int sendBillGeneratedSms(String phone, int billId, BigDecimal totalAmount) {
        String body = """
            {
              "flow_id": "%s",
              "sender": "%s",
              "recipients": [
                {
                  "mobiles": "%s",
                  "VAR1": "%d",
                  "VAR2": "%s"
                }
              ]
            }
            """.formatted(flowId, senderId, phone, billId, totalAmount.toPlainString());

        try {
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(MSG91_FLOW_URL))
                    .timeout(Duration.ofSeconds(10))
                    .header("authkey", authKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            return response.statusCode();
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Failed to call SMS gateway " + MSG91_FLOW_URL + ": " + e.getMessage(), e);
        }
    }
}
