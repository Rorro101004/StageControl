---
tags: [stagecontrol, hub, index]
---

# StageControl — Hub Principal

Plataforma **SaaS Multi-tenant** de gestión de torneos, venta de entradas (sandbox) y analítica competitiva para la escena **FGC** (*Street Fighter 6*, *Street Fighter IV*).

## Mapa de Conocimiento (Grafo)
- **Plano Técnico Oficial:** [[architecture]]
- **Hoja de Ruta y Alcance:** [[01-Roadmap-Hitos]]
- **Stack del Hito 1 (Guía de Estudio):** [[02-Stack-Hito-1]]
- **Evaluación Técnica Pendiente:** [[03-Grill-Me-Pendiente]]
- **Registro de Cambios:** [[changelog]]

## Flujo Distribuido del Hito 1
```mermaid
flowchart LR
    U["Usuario / Staff"] -->|"HTTP + JWT"| J["[[Java-SpringBoot-JPA-JWT]]"]
    J -->|"JPA + Commit"| PG["[[PostgreSQL-y-Flyway]]"]
    J -->|"AFTER_COMMIT (XADD)"| R["[[Redis-Streams]]"]
    R -->|"XREADGROUP (BLOCK 5000)"| P["[[Python-FastAPI-Worker]]"]
    P -->|"Idempotencia + Elo"| PG
    P -->|"XACK"| R
```
