# build-docker-agent-ai

Docker Compose setup for the whole personal-agent-ai stack.

| Service           | Source               | Host port | Depends on (healthy)         |
|-------------------|----------------------|-----------|------------------------------|
| `mongodb`         | image `mongo:8.0`    | 27017     | –                            |
| `postgres`        | image `postgres:18`  | 5432      | –                            |
| `ollama`          | `docker/ollama`      | 11434     | –                            |
| `agent-ai`        | `../agent-ai`        | 8081      | `mongodb`, `ollama`          |
| `agent-ai-users`  | `../agent-ai-users`  | 8082      | `postgres`                   |
| `agent-ai-client` | `../agent-ai-client` | 4200      | `agent-ai`, `agent-ai-users` |

Startup order: **databases + Ollama → Java servers → client**. Every service has a
`healthcheck`, and `depends_on: condition: service_healthy` enforces the order.

## Usage

```bash
cd build-docker-agent-ai
cp .env.example .env          # fill in passwords and JWT_SECRET (same value the services used so far)
docker compose up -d --build
docker compose ps             # status / health
docker compose logs -f ollama # first start pulls the models and can take a while
```

With an NVIDIA GPU: `docker compose -f docker-compose.yml -f docker-compose.gpu.yml up -d --build`

Client: http://localhost:4200

## Layout

```
build-docker-agent-ai/
├── docker-compose.yml        # full stack
├── docker-compose.gpu.yml    # optional GPU override for Ollama
├── .env.example              # configuration and secrets (copy to .env)
└── docker/
    ├── agent-ai/             # multi-stage: Gradle build -> JRE 21
    ├── agent-ai-users/       # multi-stage: Gradle build -> JRE 21
    ├── agent-ai-client/      # multi-stage: Node 22 build -> nginx + nginx.conf
    └── ollama/               # Ollama image + entrypoint that pulls the models
```

Images are built entirely inside Docker (no need to run `gradlew build` or
`npm install` beforehand). The existing `docker/Dockerfile` files in the Java projects
and the old docker-compose files in the `*-docker` folders are neither used nor changed.

## Application configuration

No application code was changed. Spring Boot reads environment variables
(relaxed binding), so compose overrides `application.yaml`:

- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` – same as in the existing `.env` files
- `OLLAMA_HOST=http://ollama:11434`, `OLLAMA_MODEL`, `OLLAMA_EMBEDDINGMODEL` → `ollama.*`
- `CLIENT_URL` → `client.url` (CORS)

The Angular client uses relative API URLs (`/api`, see
`src/app/config/server-connection.const.ts`). In this setup the client's nginx
(`docker/agent-ai-client/nginx.conf`) proxies `/api/chatService` to `agent-ai:8081` and
`/api/userAuthService`, `/api/userService` to `agent-ai-users:8082`, so the browser only talks
to http://localhost:4200. For `ng serve` the same routing is done by `agent-ai-client/proxy.conf.json`.
Ports 8081/8082 are still published for direct API access (Postman, debugging).

## Moving to Kubernetes

The setup is structured to map 1:1:

| Compose                                    | Kubernetes                                                                 |
|--------------------------------------------|----------------------------------------------------------------------------|
| service (`agent-ai`, `postgres`, …)        | `Deployment` / `StatefulSet` + `Service` with the same name (DNS unchanged: `mongodb`, `postgres`, `ollama`) |
| `.env` values – passwords, `JWT_SECRET`    | `Secret`                                                                   |
| other variables                            | `ConfigMap`                                                                |
| named volumes                              | `PersistentVolumeClaim` (StatefulSet `volumeClaimTemplates`)               |
| `healthcheck`                              | `readinessProbe` / `livenessProbe` (TCP 8081/8082, HTTP `/healthz` for the client) |
| `depends_on`                               | `initContainers` waiting for dependencies, or probes + restarts            |
| `nginx.conf`                               | `ConfigMap` mounted at `/etc/nginx/conf.d`                                 |
| `docker-compose.gpu.yml`                   | `resources.limits: nvidia.com/gpu: 1`                                      |
| images `personal-agent-ai/*:${IMAGE_TAG}`  | push to a registry and use the same tag in manifests                       |

Containers have no `container_name` and no host paths (everything uses named volumes),
and Java runs as non-root with `MaxRAMPercentage` so it respects pod memory limits.

Recommended next step: add `spring-boot-starter-actuator` (better probes via
`/actuator/health/readiness`). The Kubernetes version of this setup lives in
`../build-cluster-kubernetes-agent-ai`.
