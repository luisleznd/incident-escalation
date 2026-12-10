# incident-escalation

Camunda 8 **Self-Managed, hosted on a VPS with Docker Compose**, proof of concept. One executable BPMN file, three Java job workers, a JSON rule table, a static on-call roster and repeatable happy/breach scenarios. Process ID and name: `incident-escalation`. No Camunda 7 engine or external-task API.

**Watch the [90-second live Operate demo](https://github.com/luisleznd/incident-escalation/releases/download/v0.1.0/incident-escalation-demo.mp4).** Both scenarios passed against Camunda 8.10.13 on the VPS. [Recording details and evidence](docs/demo-recording.md).

[![Watch the 90-second Operate demo](docs/demo-preview.png)](https://github.com/luisleznd/incident-escalation/releases/tag/v0.1.0)

This repository is public from its first commit. The implementation is delivered through separate process, worker, and scenario branches with merge commits.

Proof of concept only. No frontend, application login, production paging, or rule database. The Camunda engine uses H2 for its own persistence. VPS access is private through SSH. Optional Camunda SaaS connectivity remains available in the Java client.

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

The initial scaffold was pushed before implementation began. Three separate pull requests preserve real merge commits:

1. [Process, timer decisions and JSON policy](https://github.com/luisleznd/incident-escalation/pull/1)
2. [Three Java workers and verification](https://github.com/luisleznd/incident-escalation/pull/2)
3. [Scenarios, CI and recording workflow](https://github.com/luisleznd/incident-escalation/pull/3)
4. [VPS Docker deployment and live demo evidence](https://github.com/luisleznd/incident-escalation/pull/4)

## Three Java workers

| Job type | Java handler | Work |
| --- | --- | --- |
| `classify` | `ClassifyWorker` | Validate alert, read rule table, compute absolute deadlines |
| `on-call` | `OnCallWorker` | Assign L1 or add L2, selected by the BPMN `action` header |
| `incident-actions` | `IncidentActionsWorker` | Record stakeholder notification or compute metrics and write report |

One JVM registers exactly three job workers. Tasks retry three times with a five-second backoff; exhausted retries create a visible Camunda incident. JSON writes use atomic replacement and deterministic names containing the incident ID and process-instance key. A plain end event follows the report job, so a failed write cannot finish the main process.

## Build and host

Use JDK 21+ and Maven 3.9+. Both the Java client and deployed Camunda engine are pinned to **8.10.13**. The engine and workers run in separate Docker containers on the VPS.

```powershell
mvn -B verify
```

Follow the [VPS Docker deployment guide](docs/vps-deployment.md) to upload the JAR, JSON files and `deploy/` directory. It includes resource limits, private port mappings, persistence and recovery commands. The lightweight engine integrates Zeebe and Operate with H2 secondary storage.

On the VPS, from `/srv/incident-escalation`:

```bash
docker compose -f deploy/compose.yaml up -d orchestration
docker compose -f deploy/compose.yaml run --rm cli deploy
docker compose -f deploy/compose.yaml up -d workers
```

Open the SSH tunnel described in the guide, then visit [Operate](http://127.0.0.1:18088/operate). Its vendor evaluation UI uses `demo` / `demo`. Host bindings are loopback-only. No application authentication feature was added.

For direct Java commands through the tunnel, copy `.env.example` to the ignored `.env`, set `CAMUNDA_MODE=self-managed`, and retain the two loopback endpoint addresses. The script loads these values for local execution. For optional SaaS connectivity, select `CAMUNDA_MODE=saas` and provide the four cluster/client values; the VPS deployment does not require them.

## Run both scenarios

In a second PowerShell terminal:

```powershell
./scripts/run-scenario.ps1 happy -VpsHost root@YOUR_VPS
./scripts/run-scenario.ps1 breach -VpsHost root@YOUR_VPS
# Or run both sequentially:
./scripts/run-scenario.ps1 both -VpsHost root@YOUR_VPS
```

The one script invokes the Java scenario driver through SSH and Docker Compose, or loads `.env` as data for a local client. It starts `incident-escalation` with `incident_id`, `service`, `severity`, `reported_at` and the `demo` profile, then publishes `incident.ack` and `incident.resolved` correlated by `incident_id`. Message IDs are stable per incident/event; TTL is five minutes. Each run uses a fresh incident ID. There is no local token simulator or frontend.

| Scenario | Acknowledgement | Resolution | Expected result |
| --- | --- | --- | --- |
| happy | ~5s after alert | ~14s after alert | One owner, no timer branches, both targets met |
| breach | ~18s after alert | ~40s after alert | L1 + L2, both timer branches, stakeholder artifact, both targets missed |

The runner prints the process-instance key for Operate, waits for the report, checks owners, both timer flags and measured targets, then prints `PASS`. If client/engine latency changes the expected outcome, it fails instead of silently reporting success. Real timers are allowed to fire; no engine time manipulation is used. One incident's metrics use its actual event timestamps, so small timing differences are expected.

## JSON outputs

Reports are written on the worker host to `reports/<incident_id>--<process_instance_key>.json`, and stakeholder notifications to its `notifications/` subdirectory. `runtime/latest-happy.json` and `runtime/latest-breach.json` point to the most recent successful scenario reports. Runtime files are ignored by Git.

Reports include service, severity, original timestamps, targets and deadlines, owners, escalation reason, notification path, `time_to_acknowledge_seconds`, `mttr_seconds`, measured target flags and the timer routes actually taken. For a single incident, `mttr_seconds` is elapsed restoration time; an average across incidents belongs in a later reporting layer.

This is a proof of concept: stakeholder notification means a durable local JSON/log entry, not delivered email or a real page. The roster is static, source timestamps are trusted, and filesystem storage assumes one worker host. Production authentication, ingress validation, shared durable storage, paging integration, roster rotation and operational recovery are intentionally outside this build. The optional SaaS mode still requires Camunda's API credentials.

## Inspect the diagram and record

Open `src/main/resources/incident-escalation.bpmn` in Camunda Modeler to inspect it. In Operate, select the instance key printed by the runner and watch the actual waits and completed branches. The [recording guide](docs/demo-recording.md) fits both cases into 90 seconds and identifies what evidence must be visible. The [release](https://github.com/luisleznd/incident-escalation/releases/tag/v0.1.0) contains the 90-second clip. The actual [happy report](docs/evidence/happy-report.json), [breach report](docs/evidence/breach-report.json) and [notification](docs/evidence/stakeholder-notification.json) are included for review.
