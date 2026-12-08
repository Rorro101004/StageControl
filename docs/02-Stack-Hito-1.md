---
tags: [stagecontrol, hito-1, stack]
---

# Stack del Hito 1 — Mapa Mental

> Volver al [[00-StageControl-Hub]] | Ver [[01-Roadmap-Hitos]]

En el Hito 1 intervienen **4 piezas principales** conectadas entre sí:

1. [[PostgreSQL-y-Flyway]] — Base de datos relacional (fuente de verdad) y migraciones automáticas de tablas.
2. [[Java-SpringBoot-JPA-JWT]] — Core transaccional: seguridad, permisos multi-tenant, torneos y registro de combates.
3. [[Redis-Streams]] — Buzón de mensajes persistente entre Java y Python.
4. [[Python-FastAPI-Worker]] — Analista en segundo plano que calcula el Ranking Elo con idempotencia.

## Regla de Oro de Propiedad (Sin colisiones)
- **Java escribe** en tablas transaccionales (`users`, `games`, `characters`, `organizations`, `organization_memberships`, `tournaments`, `tournament_participants`, `match_sets`, `match_games`).
- **Python escribe** en tablas analíticas (`player_elo_ratings`, `processed_stream_events`).
- Detalle completo de columnas y contratos JSON en [[architecture]].
