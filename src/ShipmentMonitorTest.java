public final class ShipmentMonitorTest {
    public static void main(String[] args) {
        ShipmentMonitor.ShipmentEvent delivered =
                new ShipmentMonitor.ShipmentEvent("SHP-2048", "delivered", "2026-10-23T09:30:00Z");
        ShipmentMonitor.ProofOfDelivery missing = null;
        ShipmentMonitor.Inspection result = ShipmentMonitor.inspect(delivered, missing);
        if (result.decision() != ShipmentMonitor.Decision.EXCEPTION) {
            throw new AssertionError("a delivered shipment without POD must be an exception");
        }
        ShipmentMonitor.ProofOfDelivery verified =
                new ShipmentMonitor.ProofOfDelivery("SHP-2048", "sha256:7b1", true);
        if (ShipmentMonitor.inspect(delivered, verified).decision() != ShipmentMonitor.Decision.ACCEPTED) {
            throw new AssertionError("a verified POD must accept the delivery");
        }
        System.out.println("business decision test passed");
    }
}
