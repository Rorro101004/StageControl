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
