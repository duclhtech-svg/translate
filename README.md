# Lingua — Translation and Real-time Communication

Spring Boot 3 / Java 17 layered MVC starter with Thymeleaf, Spring Security, MySQL, Redis-backed sessions and chat fan-out, MinIO object storage, and LiveKit video calls.

## Run locally

Requirements: Docker Compose v2. From the project root:

```bash
docker compose up --build
```

Open [http://localhost:8080](http://localhost:8080), create an account, and sign in. MinIO console is at [http://localhost:9001](http://localhost:9001) (`minioadmin` / `minioadmin` by default). LiveKit listens on `ws://localhost:7880`.

The Compose stack starts the app, MySQL 8, Redis 7, MinIO, and LiveKit. Persistent data is held in named Docker volumes. The local MinIO service uses a pinned `bitnamilegacy/minio` image because the upstream community container was unavailable from the configured registry during validation; that legacy image is intended only for local development. Select a currently supported MinIO/Amazon S3-compatible deployment image for production. For a deployed environment, replace all development credentials via environment variables and configure TLS, trusted websocket origins, backup/retention policies, and production-grade secrets.

### Configuration

`application.yml` uses environment variables so the same app can target Aurora MySQL, ElastiCache Redis, an S3-compatible MinIO endpoint, and a LiveKit deployment:

| Variable | Default | Purpose |
| --- | --- | --- |
| `DB_URL` | built from host/port/name | JDBC URL override |
| `DB_HOST`, `DB_PORT`, `DB_NAME` | `localhost`, `3306`, `translator` | MySQL connection |
| `DB_USERNAME`, `DB_PASSWORD` | `translator`, local-only password | MySQL credentials |
| `REDIS_HOST`, `REDIS_PORT` | `localhost`, `6379` | Redis connection |
| `MINIO_ENDPOINT`, `MINIO_PUBLIC_ENDPOINT` | `http://localhost:9000` | Internal API and browser-reachable presigned URL endpoint |
| `MINIO_ACCESS_KEY`, `MINIO_SECRET_KEY` | MinIO development credentials | MinIO credentials |
| `LIVEKIT_URL`, `LIVEKIT_API_KEY`, `LIVEKIT_API_SECRET` | local LiveKit | LiveKit token signing |
| `WEBSOCKET_ALLOWED_ORIGINS` | `http://localhost:*` | Comma-separated allowed websocket origins |

Database schema changes are managed by Flyway. Do not use the development credentials in a shared or production environment.

## Features and API

- Session-backed form authentication, Redis HTTP sessions, account registration and language preference.
- Document upload and asynchronous jobs (`PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`); raw and translated objects use separate MinIO buckets. Completed downloads use 15-minute presigned URLs.
- Room create/list/join, authenticated room membership, chat history and Redis Pub/Sub fan-out to each Spring instance. Recent messages are cached in Redis.
- LiveKit access tokens are issued only to room members; the room view can join/leave calls and render local/remote tracks.
- REST endpoints use JSON and Spring Problem Details for API errors. CSRF protection remains enabled except for the SockJS transport endpoint; STOMP room subscriptions and message sends are checked against authenticated membership.

Main endpoints:

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/auth/register` | Register JSON account |
| `POST` | `/api/translations` | Multipart upload (`file`, `sourceLanguage`, `targetLanguage`) |
| `GET` | `/api/translations` | List current user's jobs |
| `GET` | `/api/translations/{id}` | Get owned job and available download URL |
| `GET` | `/api/translations/{id}/download` | Redirect to a short-lived download URL |
| `GET`, `POST` | `/api/rooms` | List or create rooms |
| `POST` | `/api/rooms/{id}/join` | Join a room |
| `GET` | `/api/rooms/{id}/messages` | Read recent messages as a member |
| `POST` | `/api/livekit/token?roomId={id}` | Generate a room-member LiveKit token |
| `POST` | `/api/users/me/language` | Update recipient translation language |
| STOMP | `/app/rooms/{id}/send` | Send a message (`content`, `translateForRecipients`) |
| STOMP | `/topic/rooms/{id}` | Subscribe to messages as a room member |

## Translation providers

`TranslationEngine` and `ChatTranslationEngine` are provider seams. The included `MockTranslationEngine` annotates `.txt` output and passes `.docx`/`.pdf` bytes through unchanged; it does **not** perform real translation. `MockChatTranslationEngine` returns the original text. Replace these beans with a production provider and a format-aware document pipeline before presenting output as a genuine translation.

## Project layout

Java sources follow the requested `config`, `controller/{mvc,api}`, `service/impl`, `repository`, `entity`, `dto`, `exception`, and `util`-ready package layout. Thymeleaf pages are under `templates/{layouts,auth,dashboard,room}`, with browser assets under `static`.
