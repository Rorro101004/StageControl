---
tags: [stagecontrol, changelog]
---

# Changelog — StageControl

> Volver al [[00-StageControl-Hub]] | Hoja de ruta: [[01-Roadmap-Hitos]]

## Fase 0 — Definición, Arquitectura e Infraestructura Base *(Completada)*
- Creada la skill de control de alcance `.opencode/skills/fgc-scope-guard/SKILL.md`.
- Cerradas las 5 reglas de dominio y documentado el esquema PostgreSQL, Redis y contratos JSON en [[architecture]].
- Generados `docker-compose.yml` (PostgreSQL 16, Redis 7, MinIO + `minio-init`), `.env.example` y `.gitignore`.
- Inicializado repositorio Git local en rama `main` (commit `ffe2431`).
- Creado el grafo de conocimiento en Obsidian (`docs/00-StageControl-Hub.md`, notas de estudio y [[03-Grill-Me-Pendiente]]).

## Hito 1 — Núcleo Distribuido y MVP Funcional *(Completado)*

### Parte 1.1 — Infraestructura Docker, Esqueleto `backend-core` y Flyway *(Completada)*
- **Docker Compose en marcha:** Sustituidas las imágenes `minio/minio:latest` y `minio/mc:latest` por `pgsty/minio:latest` y `pgsty/mc:latest` (por retirada de repositorios oficiales de MinIO en Docker Hub). Levantados y verificados en estado `healthy`: `stagecontrol-postgres` (PostgreSQL 16), `stagecontrol-redis` (Redis 7) y `stagecontrol-minio`, con `stagecontrol-minio-init` creando automáticamente el bucket `stagecontrol-assets`.
- **Esqueleto `backend-core/`:** Configurado con **Java 21**, **Spring Boot 3.5.16**, Maven Wrapper (`mvnw`/`mvnw.cmd`), `StageControlApplication`, `SecurityConfig` stateless temporal, `application.yml`, `Dockerfile` multi-etapa y `StageControlApplicationTests`.
- **Migraciones Flyway aplicadas y verificadas:**
  - `V1__init_hito1.sql`: creadas las 11 tablas del Hito 1 (`users`, `games`, `characters`, `organizations`, `organization_memberships`, `tournaments`, `tournament_participants`, `match_sets`, `match_games`, `player_elo_ratings`, `processed_stream_events`) con claves foráneas compuestas `(tournament_id, organization_id)` e índices multi-tenant.
  - `V2__seed_master_catalog.sql`: precargados `sf6` (*Street Fighter 6*, 8 personajes) y `sf4` (*Street Fighter IV*, 8 personajes).
- **Pendiente (Partes 1.3 – 1.4):** Endpoints de organizaciones/torneos/brackets/combates, productor Redis Streams (`AFTER_COMMIT`) y worker `analytics-worker/` en Python/FastAPI.

### Parte 1.2 — Auth JWT + RBAC Híbrido en `backend-core` *(Completada)*
- **Autenticación JWT stateless (`jjwt 0.12.6`, HS256):** Añadido `JwtService`, `JwtAuthenticationFilter`, `AuthenticatedUser`, `BCryptPasswordEncoder` y configuración `app.jwt.*` en `application.yml`.
- **Modelo híbrido y RBAC multi-tenant:** Implementadas entidades/repositorios `User` (`platform_role`: `SUPER_ADMIN` | `USER`) y `OrganizationMembership` (`role`: `ORG_ADMIN` | `STAFF`), más el guard `@tenantGuard` (`TenantAccessGuard`) habilitado con `@EnableMethodSecurity`.
- **Endpoints y manejo de errores:** `POST /api/v1/auth/register` (siempre asigna `USER`), `POST /api/v1/auth/login`, `GET /api/v1/auth/me` y `ApiExceptionHandler` (`400`/`401`/`403`/`409` en `ProblemDetail`).
- **Verificación:** Suite `.\mvnw.cmd test` en verde (`10/10` tests: `AuthIntegrationTest`, `TenantAccessGuardTest` y `StageControlApplicationTests`).

### Parte 1.3 — Catálogo, Multi-tenancy, Torneos y Productor Redis Streams *(Completada)*
- **Catálogo público (`catalog/`):** Entidades `Game` y `GameCharacter` + `CatalogController` (`GET /api/v1/games`, `GET /api/v1/games/{gameId}/characters`).
- **Organizaciones y membresías (`identity/`):** Entidad `Organization` y `OrganizationController` (`POST/GET /api/v1/organizations`, gestión de `ORG_ADMIN`/`STAFF` en `/{orgId}/members` protegida con `@tenantGuard`).
- **Torneos y brackets `SINGLE_ELIMINATION` (`tournament/`):** Entidades `Tournament`, `TournamentParticipant`, `MatchSet`, `MatchGame` + `TournamentController`/`TournamentService` con apertura de registro, auto-inscripción `USER`, check-in, generación de bracket con *byes* automáticos, rechazo explícito de `DOUBLE_ELIMINATION` (diferido a Hito 2), validación de personajes por juego y derivación de marcador desde `match_games`.
- **Productor Redis Streams (`events/`):** `MatchCompletedEvent` (contrato JSON v1 `snake_case`) publicado en `sc:stream:match-events` mediante `MatchEventStreamPublisher` (`@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)`).
- **Verificación:** Suite `.\mvnw.cmd test` en verde (`11/11` tests incluyendo `TournamentFlowIntegrationTest` E2E sobre PostgreSQL 16 y Redis 7).

### Parte 1.4 — Worker Analítico `analytics-worker/` en Python 3.12 + FastAPI *(Completada)*
- **Servicio FastAPI (`analytics-worker/`):** Configurados `requirements.txt`, `Dockerfile` (`python:3.12-slim`), `app/config.py` y `app/main.py` con `GET /health` y `GET /api/v1/leaderboards/{game_id}`.
- **Consumidor Redis Streams (`app/worker.py`):** Grupo `cg-analytics-worker` sobre `sc:stream:match-events` (`XREADGROUP COUNT 20 BLOCK 5000`), recuperación con `XAUTOCLAIM` (`> 30_000 ms`) y envío a `sc:stream:match-events:dlq` + `XACK` tras `3` intentos fallidos.
- **Idempotencia y Elo dinámico (`app/db.py`, `app/elo.py`):** Registro idempotente de `event_id` en `processed_stream_events` (`ON CONFLICT DO NOTHING`) y actualización transaccional de `player_elo_ratings` (`K=32`, base `1200`, bloqueo determinista `ORDER BY user_id FOR UPDATE`).
- **Verificación:** Suite `pytest` en verde (`3/3` tests contra PostgreSQL 16 y Redis 7: cálculo Elo, consumo idempotente + leaderboard y DLQ para mensajes inválidos).

## Hito 2 — Factor Visual, Analítica y Demo *(Completado)*

### Parte 2.1 — Backend Core Hito 2 (`DOUBLE_ELIMINATION`, Perfiles/S3 y SSE en vivo) *(Completada)*
- **Migración Flyway `V3__hito2.sql`:** Añadida columna `stream_embed_url` en `tournaments`, tablas Java RW (`player_profiles`, `player_characters`) y tablas Python RW (`elo_history`, `character_matchups`, `upset_alerts`).
- **`DOUBLE_ELIMINATION` y *Bracket Reset* (`tournament/`):** Generación completa de Winners, Losers y Grand Finals con propagación automática de *byes* hacia Losers, creación bajo demanda del set de *reset* (`GRAND_FINALS`, ronda 2) si gana el campeón de Losers, y `PATCH /api/v1/organizations/{orgId}/tournaments/{tournamentId}/stream-url`.
- **Perfiles competitivos y avatares S3 (`player/`):** Cliente AWS SDK v2 S3 (`2.29.52`, `forcePathStyle(true)`) apuntando a MinIO/R2, upload proxy `POST /api/v1/players/me/avatar` con validación de MIME, *magic bytes* y límite de 2 MB, directorio público filtrable `GET /api/v1/players`, ficha `GET /api/v1/players/{userId}`, `PUT /api/v1/players/me/profile` y `PUT /api/v1/players/me/characters`.
- **Bracket en vivo (SSE + Redis Pub/Sub):** `BracketLiveEventPublisher` (`AFTER_COMMIT` en `sc:pubsub:org:{orgId}:tournament:{tournamentId}`), `BracketSseService` con suscripción dinámica sobre `RedisMessageListenerContainer`, endpoint público `GET /api/v1/tournaments/{tournamentId}/stream` y apertura de los `GET` públicos de lectura en `SecurityConfig`.
- **Verificación:** Suite `.\mvnw.cmd test` en verde (`15/15` tests contra PostgreSQL 16, Redis 7 y MinIO, incluyendo `DoubleEliminationIntegrationTest`, `PlayerProfileIntegrationTest` y `BracketSseIntegrationTest`).

### Parte 2.2 — Motor Analítico Hito 2 (`analytics-worker/` Python + FastAPI) *(Completada)*
- **Persistencia analítica transaccional (`app/db.py`):** Ampliado `process_match_completed` para registrar en la misma transacción idempotente `elo_history` (`elo_before`, `elo_after`, `delta`), `character_matchups` (agregación simétrica por juego omitiendo *mirror matches*) y `upset_alerts` (`elo_gap >= 100` o `seed_gap >= 2`).
- **Caché Redis (`app/worker.py`, `app/main.py`):** Sincronización de `sc:cache:leaderboard:{game_id}:top` (`ZSET`) e invalidación/cacheado TTL `300s` de `sc:cache:matchups:{game_id}`.
- **Endpoints FastAPI y CORS (`app/main.py`, `app/config.py`):** Añadidos `GET /api/v1/games/{game_id}/matchups`, `GET /api/v1/players/{user_id}/elo-history`, `GET /api/v1/tournaments/{tournament_id}/upsets`, `GET /api/v1/upsets` y `CORSMiddleware` configurable (`CORS_ORIGINS`, por defecto `http://localhost:3000`).
- **Verificación:** Suite `.\.venv\Scripts\python.exe -m pytest -v` en verde (`5/5` tests contra PostgreSQL 16 y Redis 7 reales).

### Parte 2.3 — Seed de Organización Demo en Python (`analytics-worker/app/seed_demo.py`) *(Completada)*
- **Script HTTP idempotente (`app/seed_demo.py`):** Ejecutable con `python -m app.seed_demo`; comprueba si `stagecontrol-demo` existe en PostgreSQL antes de actuar y usa las APIs reales de `backend-core` (`httpx==0.28.1`) + drenaje síncrono de `sc:stream:match-events` vía `MatchEventsConsumer`.
- **Escena demo precargada:** Organización `StageControl Iberia`, `16` jugadores con perfiles (`country_code`, `team_tag`, `bio`), rosters `MAIN`/`POCKET` en `sf6`/`sf4` y avatares PNG generados en stdlib subidos a MinIO, más `3` torneos (`COMPLETED` 16P `DOUBLE_ELIMINATION` con *Grand Finals Reset*, `IN_PROGRESS` 8P `DOUBLE_ELIMINATION` con `stream_embed_url`, y `REGISTRATION` en `sf4`).
- **Verificación:** `.\.venv\Scripts\python.exe -m pytest -v` en verde (`8/8` tests incluyendo `tests/test_seed_demo.py`) y ejecución E2E real contra `backend-core` + Docker (`16` avatares en MinIO, `35` sets/`70` filas en `elo_history`, `38` celdas en `character_matchups`, `11` en `upset_alerts`) más segunda ejecución idempotente (`Skipped`).

### Parte 2.4 — Frontend Next.js ("Tactile Street Broadcast & Arcade Zine") y Playwright E2E *(Completada)*
- **Ajustes `backend-core/`:** Añadido CORS (`app.cors.origins`), endpoints públicos `GET /api/v1/organizations`, `GET /api/v1/tournaments/{id}`, `GET /api/v1/organizations/{orgId}/tournaments/{tId}/participants`, y `memberships` en `GET /api/v1/auth/me` (`15/15` tests en verde).
- **Frontend (`frontend/` — Next.js 16 + TypeScript + Tailwind CSS + shadcn/ui):** Configurados tokens *Tactile Street Broadcast & Arcade Zine* (`#F6F5F1` dot-grid, `#141413` 2px borders, `.hud-chamfer`, `.shadow-hard`, `.hazard-bar`, `.mirror-hatch`, `Barlow Condensed`, `IBM Plex Sans`, `JetBrains Mono`) y las 5 pantallas del Hito 2: Home (`/`), Bracket en vivo con conectores SVG + `EventSource` SSE + Stream Dock + `<Sheet>`/`<Dialog>` de reporte (`/tournaments/[id]`), Analítica con Heatmap de Matchups + Leaderboard (`/analytics`), Directorio y Ficha de Jugador con gráfica `elo_history` (`/players`, `/players/[id]`), y Portal Demo/Perfil (`/login`, `/me`).
- **Verificación Full-Stack:** `npm run build` sin errores (`8/8` rutas) y suite E2E `npx playwright test` en verde (`6/6` tests en `4.5s` contra `backend-core:8080`, `analytics-worker:8000` y `frontend:3000`).
