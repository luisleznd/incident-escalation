# 90-second live Operate demo

**[Watch or download the demo](https://github.com/luisleznd/incident-escalation/releases/download/v0.1.0/incident-escalation-demo.mp4)** · [Release](https://github.com/luisleznd/incident-escalation/releases/tag/v0.1.0)

The clip shows real Camunda 8.10.13 execution on a private VPS using Docker Compose. SaaS trial-cluster provisioning was declined for this personal project, so the runtime was changed to Self-Managed with the user's approval. This is a non-production proof of concept.

## Verified results

| Scenario | Incident | Process instance | TTA | Restoration | Owners | Result |
| --- | --- | --- | --- | --- | --- | --- |
| Happy | `INC-happy-4ba390f9` | `2251799813685689` | 5.000s | 13.999s | 1 | Both targets met; neither timer route fired |
| Breach | `INC-breach-a8e4a9eb` | `2251799813685757` | 18.000s | 39.999s | 2 | Both timer routes fired; notification recorded |

The source artifacts are the [happy report](evidence/happy-report.json), [breach report](evidence/breach-report.json) and [stakeholder notification](evidence/stakeholder-notification.json). All data is synthetic. Notification means a durable JSON/log entry addressed to the sample roster, not an actual email or page.

## What to watch

* The acknowledgement and restoration waits run in parallel.
* The happy route accepts acknowledgement and resolution within the 10-second / 30-second demo targets.
* The acknowledgement boundary timer cancels its first wait and adds L2 while retaining L1.
* The restoration boundary timer records a stakeholder notification, then continues waiting for resolution.
* Resolution completes monitoring; the report worker computes metrics and writes JSON before the outer end event.

Both absolute deadlines derive from `reported_at`. Adding L2 or receiving a late acknowledgement does not reset either target. The [timer decision record](timer-decisions.md) explains the policy and race conditions.

## Capture method

Native Operate viewport frames were captured during the real executions on December 10, 2026. The edited clip removes two navigation/loading intervals, adds explanatory captions and holds the final comparison on screen. Frames were sampled at roughly 1–2 per second and encoded into a 30 fps MP4. The camera view is cropped to emphasize the diagram; process states and colors come from Operate.

Operate's polling and indexing can lag the engine. The reports retain the actual UTC alert, acknowledgement and resolution timestamps and are the source for precise durations. The video is a 90-second walkthrough, rather than a performance benchmark.

## Reproduce

1. Follow the [VPS deployment guide](vps-deployment.md), start the engine and three workers, and open the SSH tunnel.
2. Open [Operate](http://127.0.0.1:18088/operate), sign in with the evaluation `demo` / `demo` account, and dismiss its introduction.
3. Run `./scripts/run-scenario.ps1 both -VpsHost root@YOUR_VPS`.
4. Open each process-instance key printed by the runner. Watch the active waits and completed paths.
5. Inspect the new JSON artifacts under `/srv/incident-escalation/reports` and confirm both `PASS` lines.

The runner uses real messages with a five-minute TTL and unique incident IDs for every run. Select the `demo` policy to shorten the wait; the BPMN is identical to the standard policy.
