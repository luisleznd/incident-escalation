# Camunda 8 on a private VPS with Docker Compose

This is a non-production Camunda **8.10.13 Self-Managed** deployment. SaaS provisioning was unavailable for this personal project, so the deployment moved to a user-owned VPS. It runs the real Zeebe engine and Operate, with three Java workers in a separate container. Camunda 7 is not used.

The configuration is derived from Camunda's [lightweight Docker Compose distribution](https://docs.camunda.io/docs/self-managed/quickstart/developer-quickstart/docker-compose/). H2 stores engine query data internally; incident rules and the roster are still JSON files. Connectors, Optimize, Keycloak and a separate Elasticsearch service are unnecessary for this process.

## Install

Use Docker Engine with the Compose plugin on a Linux x86-64 VPS. The tested resource limits are 2 GB for Camunda and 384 MB for each Java application container. Allow extra memory for the host and temporary CLI runs. Keep several GB of disk headroom for images, engine data and reports. This Compose setup is for evaluation, not a production cluster.

Build locally with JDK 21+ and Maven 3.9+, then upload only these project paths to `/srv/incident-escalation`:

* `deploy/`
* `config/`
* `target/incident-escalation-0.1.0-SNAPSHOT.jar`

On the VPS:

```bash
cd /srv/incident-escalation
mkdir -p reports runtime
chown 1001:1001 reports runtime
docker compose -f deploy/compose.yaml up -d orchestration
docker compose -f deploy/compose.yaml run --rm cli deploy
docker compose -f deploy/compose.yaml up -d workers
docker compose -f deploy/compose.yaml ps
```

The initializer sets ownership only on this project's two new Docker volumes. The worker runs as UID 1001, reads the JAR/configuration through read-only mounts and writes to `reports/` and `runtime/`. Rotated container logs have bounded size. Other VPS services are independent of this Compose project.

## Access Operate privately

The host mappings bind **only to 127.0.0.1**. From your computer, keep this tunnel running:

```powershell
ssh -N -L 127.0.0.1:18088:127.0.0.1:18088 -L 127.0.0.1:12650:127.0.0.1:12650 root@YOUR_VPS
```

Open [Operate](http://127.0.0.1:18088/operate). The vendor's evaluation UI uses `demo` / `demo`; no application login or frontend was built. The engine API uses the official lightweight unprotected-API setting inside this private Docker/SSH boundary. Do not publish these API ports on a public interface.

## Run scenarios on demand

From Windows, the existing single script can invoke the VPS:

```powershell
./scripts/run-scenario.ps1 happy -VpsHost root@YOUR_VPS
./scripts/run-scenario.ps1 breach -VpsHost root@YOUR_VPS
./scripts/run-scenario.ps1 both -VpsHost root@YOUR_VPS
```

Or run directly on the VPS:

```bash
docker compose -f deploy/compose.yaml run --rm cli scenario both
```

The runner and workers share the report mounts on the VPS. This matters: a runner on a different machine would otherwise wait on the wrong local filesystem. Messages and timers run in the real VPS engine. The Java client also retains optional SaaS support through `CAMUNDA_MODE=saas`; Compose explicitly selects `self-managed`.

## Operate and recover

```bash
docker compose -f deploy/compose.yaml logs --tail 100 workers
docker compose -f deploy/compose.yaml logs --tail 100 orchestration
docker compose -f deploy/compose.yaml restart workers
# Stop the project while preserving its data:
docker compose -f deploy/compose.yaml down
```

Reports and notification artifacts remain in the host `reports/` directory. `runtime/latest-happy.json` and `runtime/latest-breach.json` identify the most recent successful cases. Docker volumes preserve the process history across container restarts. Do not add `-v` to the stop command unless you intend to delete engine history.
