---
tags: [stagecontrol, study-notes, redis, streams]
---

# Redis Streams (Mensajería Asíncrona)

> Parte de [[02-Stack-Hito-1]] | Contratos JSON en [[architecture]]

## ¿Por qué Redis Streams y no Pub/Sub?
Pub/Sub pierde mensajes si el consumidor está caído. **Redis Streams** guarda los eventos en un log persistente (`sc:stream:match-events`) hasta que [[Python-FastAPI-Worker]] los procesa y confirma.

## Comandos Clave del Hito 1
- **`XADD`:** [[Java-SpringBoot-JPA-JWT]] publica el evento `MATCH_COMPLETED` tras el `COMMIT` en [[PostgreSQL-y-Flyway]].
- **`XREADGROUP` + `BLOCK 5000`:** Python lee en grupo (`cg-analytics-worker`). El bloqueo de 5 segundos reacciona al instante cuando llegan mensajes, pero ahorra comandos en reposo para respetar la capa gratuita de **Upstash**.
- **`XACK`:** Python confirma el mensaje solo después de guardar el Elo en PostgreSQL.
- **`XAUTOCLAIM` + DLQ:** Si un worker muere antes del `XACK`, los mensajes pendientes (`> 30s`) se reclaman. Si un mensaje falla más de 3 veces, se mueve a `sc:stream:match-events:dlq`.

Relacionado con: [[03-Grill-Me-Pendiente]]
