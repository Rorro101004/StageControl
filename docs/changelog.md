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

## Hito 1 — Núcleo Distribuido y MVP Funcional *(En Progreso)*

### Parte 1.1 — Infraestructura Docker, Esqueleto `backend-core` y Flyway *(Completada)*
- **Docker Compose en marcha:** Sustituidas las imágenes `minio/minio:latest` y `minio/mc:latest` por `pgsty/minio:latest` y `pgsty/mc:latest` (por retirada de repositorios oficiales de MinIO en Docker Hub). Levantados y verificados en estado `healthy`: `stagecontrol-postgres` (PostgreSQL 16), `stagecontrol-redis` (Redis 7) y `stagecontrol-minio`, con `stagecontrol-minio-init` creando automáticamente el bucket `stagecontrol-assets`.
- **Esqueleto `backend-core/`:** Configurado con **Java 21**, **Spring Boot 3.5.16**, Maven Wrapper (`mvnw`/`mvnw.cmd`), `StageControlApplication`, `SecurityConfig` stateless temporal, `application.yml`, `Dockerfile` multi-etapa y `StageControlApplicationTests`.
- **Migraciones Flyway aplicadas y verificadas:**
  - `V1__init_hito1.sql`: creadas las 11 tablas del Hito 1 (`users`, `games`, `characters`, `organizations`, `organization_memberships`, `tournaments`, `tournament_participants`, `match_sets`, `match_games`, `player_elo_ratings`, `processed_stream_events`) con claves foráneas compuestas `(tournament_id, organization_id)` e índices multi-tenant.
  - `V2__seed_master_catalog.sql`: precargados `sf6` (*Street Fighter 6*, 8 personajes) y `sf4` (*Street Fighter IV*, 8 personajes).
- **Pendiente (Partes 1.2 – 1.4):** Auth JWT + RBAC híbrido, endpoints de organizaciones/torneos/brackets/combates, productor Redis Streams (`AFTER_COMMIT`) y worker `analytics-worker/` en Python/FastAPI.
