---
tags: [stagecontrol, study-notes, python, fastapi, elo]
---

# Python 3.12 + FastAPI (Worker Analítico)

> Parte de [[02-Stack-Hito-1]] | Contratos JSON en [[architecture]]

## Responsabilidad en StageControl
- **Trabajo principal (asíncrono):** Escuchar [[Redis-Streams]], calcular el **Ranking Elo** dinámico por `(user_id, game_id)` y persistirlo en `player_elo_ratings` en [[PostgreSQL-y-Flyway]].
- **Endpoints REST:** Exponer `/health` y consultas rápidas de clasificaciones/analítica (en Hito 2: matriz de matchups y *upsets*; en Hito 3: generación de PDF/QR en S3).

## Idempotencia (*At-least-once* → Efecto *Exactly-once*)
Si Python guarda el Elo en PostgreSQL pero se cae justo antes de enviar `XACK` a Redis, Redis reenviará el mismo evento.
- **Solución:** En la **misma transacción SQL**, Python inserta `event_id` en `processed_stream_events`. Si ya existía, omite el recálculo y simplemente confirma con `XACK`.

Relacionado con: [[03-Grill-Me-Pendiente]]
