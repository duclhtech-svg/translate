# Lingua — Translation and Real-time Communication

Spring Boot 3 / Java 17 layered MVC starter with Thymeleaf, Spring Security, MySQL, Redis-backed sessions and chat fan-out, MinIO object storage, and LiveKit video calls.

## Run locally

Requirements: Docker Compose v2. From the project root:

```bash
docker compose up --build
```

Open [http://localhost:8080](http://localhost:8080), create an account, and sign in. MinIO console is at [http://localhost:9001](http://localhost:9001) (`minioadmin` / `minioadmin` by default). LiveKit listens on `ws://localhost:7880`.

The Compose stack starts the app, MySQL 8, Redis 7, MinIO, and LiveKit. Persistent data is held in named Docker volumes. The local MinIO service uses a pinned `bitnamilegacy/minio` image because the upstream community container was unavailable from the configured registry during validation; that legacy image is intended only for local development. Select a currently supported MinIO/Amazon S3-compatible deployment image for production. For a deployed environment, replace all development credentials via environment variables and configure TLS, trusted websocket origins, backup/retention policies, and production-grade secrets. Compose passes the same `LIVEKIT_API_KEY` and `LIVEKIT_API_SECRET` to both the app and LiveKit server.

### GitHub Codespaces

The Compose file uses the Codespaces-provided `CODESPACE_NAME` and `GITHUB_CODESPACES_PORT_FORWARDING_DOMAIN` to create the browser-facing MinIO URL. WebSocket origins allow the Codespaces forwarding domain, and the LiveKit browser client derives the signaling URL from the current `-8080` app hostname. Run `docker compose up --build` and open the forwarded 8080 port. The `.devcontainer/devcontainer.json` forwards the app (8080), MinIO API (9000), and LiveKit signaling/TCP ICE (7880/7881) as public ports. MySQL (3306), Redis (6379), and the MinIO console (9001) remain private.

If running outside Codespaces, override `MINIO_PUBLIC_ENDPOINT` with `http://localhost:9000` (and keep `LIVEKIT_URL=ws://localhost:7880`). For an existing Codespace, use the Ports panel to forward the newly listed ports or rebuild the dev container to apply `devcontainer.json`. Docker Compose publishes LiveKit's local UDP media ports (`7882` and `50000-50100`), but Codespaces forwards TCP only; signaling can be reached, while reliable video/audio media requires LiveKit Cloud or another UDP-capable host.

The room client joins even when the browser has no microphone or camera; it publishes whichever local tracks are available and shows a warning for unavailable devices. Once connected, microphone, camera, and screen-share controls stay visible; screen sharing does not require a camera or microphone.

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
| `GEMINI_API_KEY` | unset | Optional server-side key for Gemini Live Smart transcription |
| `GOOGLE_APPS_SCRIPT_URL` | unset | Deployed Apps Script web app `/exec` URL |
| `GOOGLE_APPS_SCRIPT_TOKEN` | unset | Must match the script's `TRANSLATION_API_TOKEN` property |
| `WEBSOCKET_ALLOWED_ORIGINS` | `http://localhost:*` | Comma-separated allowed websocket origins |

Database schema changes are managed by Flyway. Do not use the development credentials in a shared or production environment.

## Features and API

- Session-backed form authentication, Redis HTTP sessions, account registration and language preference.
- Document upload and asynchronous jobs (`PENDING`, `PROCESSING`, `COMPLETED`, `FAILED`); raw and translated objects use separate MinIO buckets. Completed downloads use 15-minute presigned URLs.
- Room create/list/join/leave, authenticated two-person room membership, chat history and Redis Pub/Sub fan-out to each Spring instance. A room stores its language pair; the creator starts on the first language and the partner starts on the reverse direction. Recent messages are cached in Redis. Each message retains its source language and is displayed in both room languages, ordered for each participant. Room chat, participant/call panels, and remote screen shares support fullscreen viewing.
- LiveKit access tokens are issued only to room members; the room view can join/leave calls and render local/remote tracks.
- In a LiveKit room, browser speech recognition can transcribe the enabled microphone or audio from a selected screen/tab. Interim text appears live; recognized text is sent and translated after 2.5 seconds of silence, at a sentence boundary around 35 whitespace-separated tokens (Vietnamese syllables), and no later than 60 tokens or 500 characters. If the browser omits punctuation, the client adds commas between finalized recognition segments/chunks and a period when a speech segment ends; letters after commas are lowercased for natural sentence continuation. Room settings can opt into Gemini Live Smart transcription instead. That option is off by default; when enabled, microphone or selected system audio is relayed through the authenticated app server to Google. Usage charges may apply, and Google's free-tier data-use terms may allow data to improve its products. The Gemini API key stays server-side. Configure `GEMINI_API_KEY` in the app environment and restart the app to enable the toggle. Gemini live sessions are limited to 10 minutes; the client proactively starts a replacement after 9 minutes, briefly queues audio during the handoff, and automatically retries an unexpected upstream disconnect while preserving queued audio. Gemini audio is not published as call audio. The browser recognizer may also process audio online; system audio capture requires a browser that supports screen/tab audio sharing. For system audio translation, the selected screen video is shared with the call while its captured audio is used for transcription.
- REST endpoints use JSON and Spring Problem Details for API errors. CSRF protection remains enabled except for the SockJS transport endpoint; STOMP room subscriptions and message sends are checked against authenticated membership.

The Thymeleaf interface is split into `/` (workspace), `/translate/text`, `/translate/document`, and `/rooms`; individual room conversations are available at `/rooms/{id}`. Text, chat, and TXT document translations use the configured Google Apps Script web app.

Main endpoints:

| Method | Path | Purpose |
| --- | --- | --- |
| `POST` | `/api/auth/register` | Register JSON account |
| `POST` | `/api/translations` | Multipart upload (`file`, `sourceLanguage`, `targetLanguage`) |
| `GET` | `/api/translations` | List current user's jobs |
| `GET` | `/api/translations/{id}` | Get owned job and available download URL |
| `GET` | `/api/translations/{id}/download` | Redirect to a short-lived download URL |
| `POST` | `/api/text-translations` | Translate text (`text`, `sourceLanguage`, `targetLanguage`) |
| `GET`, `POST` | `/api/rooms` | List rooms or create one with `name`, `languageA`, and `languageB` |
| `POST` | `/api/rooms/{id}/join` | Join a room |
| `POST` | `/api/rooms/{id}/leave` | Leave a room and remove the current user's membership |
| `GET` | `/api/rooms/{id}/messages` | Read recent messages as a member |
| `POST` | `/api/livekit/token?roomId={id}` | Generate a room-member LiveKit token |
| `POST` | `/api/users/me/language` | Update recipient translation language |
| STOMP | `/app/rooms/{id}/send` | Send a message (`content`, optional `sourceLanguage`, `targetLanguage`, `translateForRecipients`) |
| STOMP | `/app/rooms/{id}/gemini-stt` | Authenticated start/audio/stop relay for optional Gemini transcription |
| STOMP | `/topic/rooms/{id}` | Subscribe to messages as a room member |

## Translation providers

Text, chat, and TXT document translation call the Google Apps Script web app in `google-apps-script-translation.gs`. Deploy the script as a web app, set its `TRANSLATION_API_TOKEN` Script Property, and configure the same token plus the deployed `/exec` URL through `GOOGLE_APPS_SCRIPT_TOKEN` and `GOOGLE_APPS_SCRIPT_URL`. DOCX and PDF uploads are not supported because this script accepts plain text only. Calls are split into batches within the script's 20,000-character request limit.

## Project layout

Java sources follow the requested `config`, `controller/{mvc,api}`, `service/impl`, `repository`, `entity`, `dto`, `exception`, and `util`-ready package layout. Thymeleaf pages are under `templates/{layouts,fragments,auth,dashboard,translation,room}`, with browser assets under `static`.
