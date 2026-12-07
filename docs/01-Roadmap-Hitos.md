---
tags: [stagecontrol, roadmap, scope-guard]
---

# Hoja de Ruta — 3 Hitos Cerrados

> Volver al [[00-StageControl-Hub]] | Plano técnico: [[architecture]]

Controlada por la regla de alcance **`fgc-scope-guard`**: no se implementa nada de un hito futuro hasta cerrar el hito activo, manteniendo siempre la restricción **Zero-Cost Cloud** (Neon, Upstash, Cloudflare R2, Render/Oracle, Vercel).

## Hito 1 — Núcleo Distribuido y MVP Funcional *(Actual — Pendiente de [[03-Grill-Me-Pendiente]])*
- Infraestructura local Docker Compose (PostgreSQL 16, Redis 7, MinIO).
- Migraciones con [[PostgreSQL-y-Flyway]] y catálogo inicial (SF6, SF4).
- Auth JWT stateless, RBAC híbrido y torneos **Single Elimination** en [[Java-SpringBoot-JPA-JWT]].
- Publicación de `MATCH_COMPLETED` en [[Redis-Streams]] tras `AFTER_COMMIT`.
- Consumo asíncrono, idempotencia y Ranking Elo por `(user_id, game_id)` en [[Python-FastAPI-Worker]].

## Hito 2 — Factor Visual, Analítica y Demo *(Diferido)*
- **Double Elimination** (Winners/Losers + Grand Finals Reset).
- Perfiles competitivos y avatares en S3 (MinIO / Cloudflare R2).
- Matriz de matchups (`character_matchups`), `elo_history` y detección de *upsets*.
- Frontend en Next.js (bracket en vivo SSE/WS, heatmap, fichas de jugador) + script seed de Organización Demo.

## Hito 3 — Concurrencia, Ticketing Sandbox y Simulación *(Diferido)*
- Checkout de entradas con reserva temporal TTL en Redis (script Lua atómico para evitar sobreventa).
- Webhook de pago sandbox (`PENDING` → `PAID`) y stream `sc:stream:ticket-events`.
- Generación de PDF/imagen con QR en Python subida a S3/R2 (`ticket_assets`).
- Check-in para `STAFF` y botón **"Simular Ronda en Vivo"**.

Ver historial de avance en [[changelog]].
