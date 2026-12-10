# incident-escalation

Camunda 8 **SaaS** proof of concept. One executable BPMN file, three Java job workers, a JSON rule table, a static on-call roster and repeatable happy/breach scenarios. Process ID and name: `incident-escalation`. No Camunda 7 engine or external-task API.

This repository is public from its first commit. The implementation is being delivered through separate process, worker, and scenario branches with merge commits.

Proof of concept only. No frontend, application login, production paging, or database. Camunda SaaS still requires its own API credentials; secrets never belong in this repository.

![Incident escalation diagram](docs/incident-escalation.svg)

## When should an incident escalate?

**At the acknowledgement deadline, add a responder. At the restoration deadline, widen visibility. Neither action resets the incident clock.** The rule table supplies durations; the diagram decides what missing them means.

Both deadlines start at `reported_at`, rather than assignment or acknowledgement. Waiting in a queue consumes the same budget as troubleshooting. Giving L2 a fresh MTTR budget would hide the time the service has already been impaired.

The acknowledgement timer is an **interrupting boundary event on the initial `incident.ack` receive task**. It cancels that first wait, runs `escalate to L2`, preserves L1, adds L2 and logs the reason. A second, untimed receive task accepts late acknowledgement. There is exactly one L2 escalation.

The MTTR timer is an **interrupting boundary event on the initial `incident.resolved` receive task**. It records a stakeholder notification, then opens another untimed resolution wait. This ordering ensures that reporting cannot overtake an outstanding notification job. It does not mark the incident resolved or grant a new deadline. Messages have a five-minute TTL to bridge the short subscription gaps.

The waits run **in parallel** inside a monitoring subprocess. An incident that has never been acknowledged can still breach its MTTR target. Resolution terminates that subprocess and cancels obsolete acknowledgement monitoring, then the outer process computes metrics, writes the JSON report and reaches its end event. Resolution without acknowledgement produces a null TTA.

The complete rationale, timer/message race behavior and limitations are in [the timer decision record](docs/timer-decisions.md).

## Policy is configuration

[`config/severity-rules.json`](config/severity-rules.json) maps severity to acknowledgement and restoration durations. [`config/on-call-roster.json`](config/on-call-roster.json) maps service to primary, secondary and stakeholder recipients. Both are read from files; there is no database. Sample recipients use the reserved `.invalid` domain.

| Profile | Severity | Acknowledge | Restore |
| --- | --- | --- | --- |
| standard | SEV1 | 5 minutes | 1 hour |
| standard | SEV2 | 15 minutes | 4 hours |
| standard | SEV3 | 1 hour | 24 hours |
| demo | SEV1 | 10 seconds | 30 seconds |

These are explicit example targets for this proof of concept, not a claim about a production service's agreed SLOs. Demo time is compressed by selecting a separate profile; the BPMN and timer placements are identical.

## Delivery

The implementation is published in separate process, worker and scenario branches, each merged with a real merge commit. The initial scaffold was pushed before implementation began.

## Three Java workers

| Job type | Java handler | Work |
| --- | --- | --- |
| `classify` | `ClassifyWorker` | Validate alert, read rule table, compute absolute deadlines |
| `on-call` | `OnCallWorker` | Assign L1 or add L2, selected by the BPMN `action` header |
| `incident-actions` | `IncidentActionsWorker` | Record stakeholder notification or compute metrics and write report |

One JVM registers exactly three job workers. Tasks retry three times with a five-second backoff; exhausted retries create a visible Camunda incident. JSON writes use atomic replacement and deterministic names containing the incident ID and process-instance key. A plain end event follows the report job, so a failed write cannot finish the main process.

## Build and connect

Use JDK 21+ and Maven 3.9+. The pinned Camunda Java client is 8.10.13. Use a compatible Camunda 8 SaaS cluster (8.10 for the live demo); this project does not start a local engine.

```powershell
mvn -B verify
Copy-Item .env.example .env
```

Populate the four `CAMUNDA_*` values in the ignored `.env` file. This is the hosted service's machine authentication, not an application login feature. No credentials are committed. The scenario script will load `.env`; for direct Java commands, set the same names in the process environment first.

```powershell
java -jar target/incident-escalation-0.1.0-SNAPSHOT.jar deploy
java -jar target/incident-escalation-0.1.0-SNAPSHOT.jar workers
```

Run from the repository root so the JSON configuration is found. Keep the worker process running while scenarios execute. Local verification covers the official Camunda BPMN parser, timer placement, ownership preservation, deadline arithmetic, missing acknowledgement, timestamp anomalies and repeated report writes. These checks do not claim a successful SaaS execution.

Live SaaS deployment and the 90-second Operate recording require a configured Camunda SaaS cluster.
