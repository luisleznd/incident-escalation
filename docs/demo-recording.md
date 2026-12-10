# 90-second SaaS screen capture

## Current evidence status

The Java build and local tests are verified. **A live SaaS run and screen recording have not been completed.** A Camunda SaaS account/cluster and local API client configuration are required. This page is a capture plan, not a substitute video or a claim that simulated animation came from Camunda.

## Prepare

1. Create a development cluster in Camunda 8 SaaS Console. Use Camunda 8.10 to match the pinned client. A free trial is sufficient if the account offers it; this project does not purchase a plan.
2. Create a cluster API client with deployment, process-instance creation and message publishing/worker permissions. Store its values in the ignored `.env` file using `.env.example`. Do not film the client secret or the Console credential page.
3. Run `mvn -B verify`, then `./scripts/run-scenario.ps1 deploy`.
4. In one terminal, run `./scripts/run-scenario.ps1 workers`.
5. Open the `incident-escalation` process in **SaaS Operate** and fit the expanded subprocess to the canvas. Use the latest-instance list to select each new instance. Keep the diagram and instance variables visible at a readable scale. Close unrelated tabs and notifications before capturing.
6. In a second terminal, prepare `./scripts/run-scenario.ps1 both`. The runner prints each instance key immediately after starting it and validates the resulting local reports. Its messages carry a five-minute TTL.

## Shot timing

| Clip time | Screen/action | Point to demonstrate |
| --- | --- | --- |
| 0–10s | Full diagram; point to both boundary timers | Two deadlines share `reported_at`; resolution and acknowledgement monitored in parallel |
| 10–27s | Start `both`; select the happy instance | Acknowledge at ~5s, resolve at ~14s; direct routes complete |
| 27–40s | Select breach instance as it starts | Both receives active; initial acknowledgement wait canceled at ~10s |
| 40–52s | Keep breach instance selected | `escalate to L2` completes; `owners` now contains L1 and L2; late acknowledgement at ~18s |
| 52–70s | Watch restoration route | MTTR timer fires at ~30s; stakeholder notification completes; late resolution wait stays active |
| 70–80s | Resolution at ~40s; report job and end complete | Diagram history shows both escalation routes; process is completed |
| 80–90s | Compare the two actual JSON reports | Happy: one owner, targets met. Breach: two owners, both timers fired, reason and notification file |

SaaS indexing and UI refresh latency can shift these shots. Rehearse once and then capture a clean take. Keep real timestamps and timer behavior; trim pauses between shots if necessary, but do not speed up, invent or overlay fake process-token states. Operate may show the completed path after a refresh rather than animate every fast service task in real time. The visible evidence must remain actual engine state.

## Capture and verify

On Windows, an installed FFmpeg can record only the Operate browser window for 90 seconds (replace the window title with its current exact title):

```powershell
ffmpeg -f gdigrab -framerate 30 -i 'title=EXACT OPERATE WINDOW TITLE' -t 90 -an -c:v libx264 -preset veryfast -crf 23 -pix_fmt yuv420p -movflags +faststart runtime/incident-escalation-demo.mp4
ffprobe -v error -show_entries format=duration -of default=noprint_wrappers=1 runtime/incident-escalation-demo.mp4
```

Review the beginning, both timer firings, the two resolution paths and the final reports. Confirm no credentials or unrelated personal content is visible. Publish the finished clip as a GitHub Release asset and link it prominently near the top of the README. Video binaries are ignored by Git. Preserve the full reports and worker log locally as evidence; publish only the synthetic demo reports after checking them.
