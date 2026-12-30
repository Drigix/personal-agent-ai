# build-cluster-kubernetes-agent-ai

Kubernetes manifests (Kustomize) for the whole personal-agent-ai stack.
It is the cluster counterpart of [`build-docker-agent-ai`](../build-docker-agent-ai) and reuses its images.

| Component         | Kind                          | Service (DNS)            | Port  | Storage                       |
|-------------------|-------------------------------|--------------------------|-------|-------------------------------|
| `agent-ai-client` | Deployment (2 replicas)       | `agent-ai-client`        | 80    | –                             |
| `agent-ai`        | Deployment                    | `agent-ai`               | 8081  | –                             |
| `agent-ai-users`  | Deployment                    | `agent-ai-users`         | 8082  | –                             |
| `postgres`        | StatefulSet                   | `postgres` (headless)    | 5432  | PVC `data-postgres-0` 5Gi     |
| `mongodb`         | StatefulSet                   | `mongodb` (headless)     | 27017 | PVC `data-mongodb-0` 5Gi, `config-mongodb-0` 100Mi |
| `ollama`          | StatefulSet                   | `ollama` (headless)      | 11434 | PVC `models-ollama-0` 20Gi    |
| `ollama-model-pull` | Job                         | –                        | –     | writes into Ollama's PVC      |
| `agent-ai`        | Ingress (`ingressClassName: nginx`) | host `agent-ai.local` | 80 | –                          |

Everything lives in the `personal-agent-ai` namespace. Service names match the docker-compose
service names, so the hosts used by the applications (`mongodb`, `postgres`, `ollama`) are unchanged.

## Layout

```
build-cluster-kubernetes-agent-ai/
├── kustomization.yaml          # entry point: namespace, generators, images, resource list
├── namespace.yaml
├── config/
│   ├── app.env                 # -> ConfigMap agent-ai-config (non-secret values)
│   ├── secrets.env.example     # -> template for config/secrets.env -> Secret agent-ai-secrets
│   └── nginx.conf              # -> ConfigMap agent-ai-client-nginx (mounted into the client pod)
├── databases/
│   ├── postgres.yaml           # headless Service + StatefulSet + volumeClaimTemplate
│   └── mongodb.yaml            # headless Service + StatefulSet + volumeClaimTemplates
├── ollama/
│   ├── ollama.yaml             # headless Service + StatefulSet + volumeClaimTemplate for models
│   └── model-pull-job.yaml     # Job pulling OLLAMA_MODEL and OLLAMA_EMBEDDINGMODEL
├── apps/
│   ├── agent-ai.yaml           # Service + Deployment
│   ├── agent-ai-users.yaml     # Service + Deployment
│   └── agent-ai-client.yaml    # Service + Deployment
├── ingress/
│   └── ingress.yaml            # path-based routing to the three services
└── components/
    └── ollama-gpu/             # optional: nvidia.com/gpu limit for Ollama
```

## Routing (Ingress)

One host, routed by path. The backends already use distinct prefixes, so no rewrite is needed:

| Path                     | Service          | Port |
|--------------------------|------------------|------|
| `/api/chatService`       | `agent-ai`       | 8081 |
| `/api/userAuthService`   | `agent-ai-users` | 8082 |
| `/api/userService`       | `agent-ai-users` | 8082 |
| `/` (everything else)    | `agent-ai-client`| 80   |

Annotations raise the request body limit to 10 MB (file uploads up to 8 MB) and the proxy
timeouts to 300 s (LLM responses on CPU are slow). Annotations for both `ingress-nginx`
(`nginx.ingress.kubernetes.io/*`) and the F5 NGINX Ingress Controller (`nginx.org/*`) are set;
each controller ignores the other's.

The Angular client uses relative API URLs (`/api`), so the browser calls the same host
(`agent-ai.local`) and the Ingress forwards the request to the right backend. The client pod's
nginx (`config/nginx.conf`) only serves static files - unlike the Docker Compose variant it has
no `/api` proxy, because the Ingress routes `/api/*` before requests reach it.

> **Note – ingress-nginx is retired.** The community `kubernetes/ingress-nginx` controller
> reached end of life in March 2026 and no longer receives fixes. The manifests work with it
> (and with any controller exposing the `nginx` IngressClass, e.g. F5 NGINX Ingress Controller),
> but for a long-lived cluster consider the F5 NGINX controller or a Gateway API implementation.

## Why Ollama is a StatefulSet

The Ollama server process is stateless, but the downloaded models (several GB) are state:
without a persistent volume every pod restart would re-download them. The model volume is
`ReadWriteOnce`, and a Deployment's default `RollingUpdate` would start the new pod before the
old one releases the volume (it can hang when the pods land on different nodes). A StatefulSet
stops the old pod first and gives each replica its own stable PVC via `volumeClaimTemplates`.
(A Deployment + standalone PVC + `strategy: Recreate` would be an equivalent alternative.)

Models are not pulled by a custom entrypoint any more. The stock `ollama/ollama` image runs the
server, and the `ollama-model-pull` Job uses the ollama CLI against `http://ollama:11434`, so the
models are stored in the server's PVC. `agent-ai` waits in an init container until both models
are available, which mirrors the `depends_on: service_healthy` behaviour from docker-compose.

## What was added beyond the basic request

- **Namespace** `personal-agent-ai`.
- **Kustomization** with `configMapGenerator`/`secretGenerator`: the generated names get a
  content hash, so changing a config value or secret automatically rolls the dependent pods.
- **Probes**: startup/readiness/liveness for every container (TCP for the Java services, as there
  is no actuator yet; `/healthz` for the client; `pg_isready` and `mongosh ping` for the databases;
  `GET /` for Ollama).
- **Resources**: requests and memory limits for every container (Java heap follows the limit
  through `-XX:MaxRAMPercentage=75`).
- **Init containers** waiting for MongoDB, PostgreSQL and the Ollama models (startup order).
- **Model pull Job** for Ollama.
- **nginx.conf as a ConfigMap** for the client, so it can be changed without rebuilding the image.
- **Optional GPU component** (equivalent of `docker-compose.gpu.yml`).
- **Ingress tuning**: body size and timeouts, prepared (commented) TLS section.

## Usage

### 1. Prerequisites

- A cluster (minikube, kind, k3d, Docker Desktop or a cloud cluster) with a default StorageClass.
- An NGINX ingress controller providing the `nginx` IngressClass, e.g.
  - minikube: `minikube addons enable ingress`
  - otherwise install the controller of your choice (see the note above).

### 2. Images

Build the images with the docker-compose setup and make them available to the cluster:

```bash
cd ../build-docker-agent-ai
docker compose build agent-ai agent-ai-users agent-ai-client

# local clusters - load the images directly:
minikube image load personal-agent-ai/agent-ai:latest personal-agent-ai/agent-ai-users:latest personal-agent-ai/agent-ai-client:latest
# kind: kind load docker-image personal-agent-ai/agent-ai:latest ...

# remote clusters - tag and push to a registry, then set newName/newTag under "images"
# in kustomization.yaml (e.g. newName: ghcr.io/<user>/agent-ai, newTag: 1.0.0)
```

### 3. Secrets and configuration

```bash
cd build-cluster-kubernetes-agent-ai
cp config/secrets.env.example config/secrets.env   # fill in real passwords and JWT_SECRET
```

`config/secrets.env` is git-ignored; `kubectl apply -k` fails without it on purpose.
Non-secret values (database names, models, `CLIENT_URL`, `JAVA_OPTS`) are in `config/app.env`.

### 4. Host name

Point `agent-ai.local` at the ingress controller's address (`minikube ip`, `127.0.0.1` for
Docker Desktop / kind with port mapping, or the LoadBalancer IP):

```
# C:\Windows\System32\drivers\etc\hosts  or  /etc/hosts
127.0.0.1  agent-ai.local
```

### 5. Deploy

```bash
kubectl apply -k .
kubectl -n personal-agent-ai get pods,pvc,ingress
kubectl -n personal-agent-ai logs -f job/ollama-model-pull   # first pull takes a while
```

Open http://agent-ai.local.

Render the manifests without applying: `kubectl kustomize .`

GPU for Ollama: uncomment `components:` in `kustomization.yaml`.

### Useful commands

```bash
# re-run the model pull after changing OLLAMA_MODEL (the Job spec is immutable)
kubectl -n personal-agent-ai delete job ollama-model-pull --ignore-not-found && kubectl apply -k .

# direct access without the Ingress
kubectl -n personal-agent-ai port-forward svc/agent-ai 8081:8081
kubectl -n personal-agent-ai port-forward svc/postgres 5432:5432
```

## Data persistence

- PVCs created from `volumeClaimTemplates` are **not** deleted when a pod or the StatefulSet is
  deleted or restarted, so data survives restarts, upgrades and rescheduling.
- `kubectl delete namespace personal-agent-ai` **does** delete the PVCs (and, with the usual
  `reclaimPolicy: Delete`, the data). Use `kubectl delete -k .` carefully, or set the
  StorageClass / PV reclaim policy to `Retain` for important data.
- Secrets for the databases are only used on the **first** initialization of an empty volume;
  changing `POSTGRES_PASSWORD` / `MONGO_PASSWORD` later does not change the existing users.
- Back up the databases (`pg_dump`, `mongodump`, or volume snapshots) – a PVC is not a backup.

## Recommended next steps

- Add `spring-boot-starter-actuator` and switch the Java probes to
  `/actuator/health/readiness` and `/actuator/health/liveness`.
- Pin image versions (`ollama/ollama`, application images) instead of `latest`.
- TLS via cert-manager (section prepared in `ingress/ingress.yaml`).
- NetworkPolicies (only the apps may reach the databases and Ollama), a secrets manager
  (Sealed Secrets / External Secrets) and an HPA for the stateless services.
