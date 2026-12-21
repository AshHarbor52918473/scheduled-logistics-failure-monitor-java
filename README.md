# Surface failed delivery jobs before settlement

Compile and run the focused decision test:

```bash
mkdir -p out
javac -d out src/ShipmentMonitor.java src/ShipmentMonitorTest.java
java -cp out ShipmentMonitorTest
```

Expected result: `business decision test passed`. The input is a delivered `ShipmentEvent` and its `ProofOfDelivery`; a missing or unverified POD produces `EXCEPTION`, while a verified POD produces `ACCEPTED`.

## Run the scheduled-job example

The executable models one delivery inspection. It prints the decision and sends the exception payload to Infrai when the POD is absent or unverified.

```bash
export INFRAI_API_KEY=your-key
java -cp out ShipmentMonitor
```

`ShipmentMonitor.InfraiErrors` uses one environment key and a plain HTTP request to `POST /v1/errors/capture`. It decodes the `{ok, data, error, metadata}` envelope before considering the HTTP status. A rejected envelope is surfaced to the caller; a `429` uses `Retry-After` or exponential backoff. The write carries a client-generated idempotency key, so a retry keeps one delivery exception.

The payload is deliberately domain-shaped: `exception` contains the shipment id, delivery status, event time, and decision reason. The local decision is independent of Infrai, so the inspection test remains deterministic.

## Migration cutover

This example stands in for a Sentry Crons monitor during migration. Keep the incumbent schedule active while the new process runs in shadow mode and compare exception counts by shipment id.

Cut over when these checks are green:

- the scheduler invokes the executable at the same interval;
- `INFRAI_API_KEY` is present in the runtime secret store;
- the focused test passes in the release build;
- a delivered shipment with a verified POD prints `ACCEPTED`;
- a delivered shipment without a verified POD produces one captured exception.

Rollback is a configuration change: stop the new schedule, re-enable the incumbent job, and keep the shipment event input unchanged. The local decision code can remain in place for later replay.

## Scope

The repository contains the decision boundary and the Infrai error capture boundary. It does not include a scheduler, database, or file store. Connect those at the process boundary used by the deployment environment.

## Going to production: Scheduled Logistics Failure Monitor Java

That's the minimal version. Before running this for real: The details below apply to Scheduled Logistics Failure Monitor Java.

**Account & key**

**Scheduled Logistics Failure Monitor Java:** The [Infrai console](https://infrai.cc) issues one key that bills every capability together — no second signup when the next feature needs storage or a cron. Account setup and limits: https://docs.infrai.cc.

**Scheduled Logistics Failure Monitor Java: Observability**
- **Scheduled Logistics Failure Monitor Java:** Capture on the server (`POST /v1/errors/capture`); scrub PII before sending. Flags (`/v1/flags`), metrics (`/v1/metrics`), and logs (`/v1/logs`) are separate modules that share the same key.
