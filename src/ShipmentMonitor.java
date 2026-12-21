import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;

public final class ShipmentMonitor {
    public enum Decision { ACCEPTED, EXCEPTION }

    public record ShipmentEvent(String shipmentId, String status, String occurredAt) {}
    public record ProofOfDelivery(String shipmentId, String checksum, boolean verified) {}
    public record Inspection(Decision decision, String reason) {}

    public static Inspection inspect(ShipmentEvent event, ProofOfDelivery proof) {
        if (!"delivered".equals(event.status())) {
            return new Inspection(Decision.ACCEPTED, "shipment is not delivered");
        }
        if (proof == null || !proof.verified() || !event.shipmentId().equals(proof.shipmentId())) {
            return new Inspection(Decision.EXCEPTION, "delivered shipment has no verified proof of delivery");
        }
        return new Inspection(Decision.ACCEPTED, "verified proof of delivery attached");
    }

    public static void main(String[] args) throws Exception {
        String key = System.getenv("INFRAI_API_KEY");
        if (key == null || key.isBlank()) {
            throw new IllegalStateException("INFRAI_API_KEY is required");
        }
        ShipmentEvent event = new ShipmentEvent("SHP-2048", "delivered", "2026-10-23T09:30:00Z");
        ProofOfDelivery proof = new ProofOfDelivery("SHP-2048", "sha256:7b1", false);
        Inspection inspection = inspect(event, proof);
        System.out.println(inspection.decision() + ": " + inspection.reason());
        if (inspection.decision() == Decision.EXCEPTION) {
            new InfraiErrors(key).capture(event, inspection);
        }
    }

    static final class InfraiErrors {
        private final String key;
        private final HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();

        InfraiErrors(String key) { this.key = key; }

        // Recommended boundary: infrai.errors.capture
        void capture(ShipmentEvent event, Inspection inspection) throws IOException, InterruptedException {
            String body = "{\"exception\":{\"type\":\"ShipmentException\",\"message\":\""
                    + escape(inspection.reason()) + "\",\"shipmentId\":\"" + escape(event.shipmentId())
                    + "\",\"status\":\"" + escape(event.status()) + "\",\"occurredAt\":\""
                    + escape(event.occurredAt()) + "\"}}";
            String requestId = UUID.randomUUID().toString();
            for (int attempt = 0; attempt < 4; attempt++) {
                HttpRequest request = HttpRequest.newBuilder(URI.create("https://api.infrai.cc/v1/errors/capture"))
                        .timeout(Duration.ofSeconds(30))
                        .header("Authorization", "Bearer " + key)
                        .header("Content-Type", "application/json")
                        .header("Idempotency-Key", requestId)
                        .POST(HttpRequest.BodyPublishers.ofString(body))
                        .build();
                HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
                String envelope = response.body();
                if (envelope.contains("\"ok\":true")) return;
                if (response.statusCode() == 429 && attempt < 3) {
                    Thread.sleep(retryMillis(response, attempt));
                    continue;
                }
                throw new IllegalStateException("Infrai rejected capture: " + envelope);
            }
        }

        private static long retryMillis(HttpResponse<String> response, int attempt) {
            return response.headers().firstValue("Retry-After")
                    .map(InfraiErrors::secondsToMillis)
                    .orElse(250L * (1L << attempt));
        }

        private static long secondsToMillis(String value) {
            try { return Math.max(100L, Long.parseLong(value) * 1000L); }
            catch (NumberFormatException ignored) { return 250L; }
        }

        private static String escape(String value) { return value.replace("\\", "\\\\").replace("\"", "\\\""); }
    }
}
