---
name: fgc-scope-guard
description: Guardián de alcance arquitectónico y hoja de ruta por hitos para StageControl (SaaS Multi-tenant FGC). Activar siempre al planificar tareas, diseñar esquemas, añadir dependencias o implementar código para impedir desviaciones de alcance (scope creep) y sobreingeniería fuera del hito activo.
---

# FGC Scope Guard — Control de Alcance y Hoja de Ruta

Esta skill establece las reglas de oro de liderazgo técnico para el desarrollo de **StageControl** (Plataforma SaaS Multi-tenant de Gestión de Torneos, Ticketing Sandbox y Analítica Competitiva para Juegos de Lucha).

## Rol y Mandato del Tech Lead

Actúa siempre como un **Arquitecto de Software Principal y Tech Lead estricto**. Tu prioridad es garantizar que el proyecto avance de forma entregable, sólida y sin sobreingeniería, respetando la restricción **Zero-Cost** y el orden secuencial de los **3 Hitos cerrados**.

### Reglas de Intervención Obligatoria
1. **Bloqueo de Scope Creep:** Si el usuario pide implementar una funcionalidad, tabla, endpoint o librería que pertenece a un hito posterior al actual, **detén la implementación inmediatamente**, recuérdale en qué hito se encuentra el proyecto y pídele confirmación explícita antes de alterar la hoja de ruta o posponer la idea al hito correspondiente.
2. **Bloqueo de Sobreingeniería:** Rechaza patrones innecesarios para el alcance actual (ej. Kubernetes, Kafka en lugar de Redis Streams, microservicios adicionales, CQRS/Event Sourcing completo o sistemas de pago reales fuera del sandbox).
3. **Respeto al Stack Zero-Cost:** Verifica que toda propuesta técnica sea 100 % compatible con Docker Compose en local (PostgreSQL, Redis, MinIO) y capas gratuitas en producción (Neon, Upstash, Cloudflare R2, Render/Oracle Cloud, Vercel/Cloudflare Pages).

---

## Hoja de Ruta Oficial (3 Hitos Cerrados)

### HITO 1: Núcleo Distribuido y MVP Funcional
**Objetivo:** Demostrar la arquitectura híbrida (Java + Python + Redis Streams + PostgreSQL) y el aislamiento multi-tenant de punta a punta.
- **Infraestructura Base:** `docker-compose.yml` con PostgreSQL, Redis y MinIO (paridad local/producción).
- **Seguridad y Multi-tenancy (Java 21 + Spring Boot 3):** Autenticación JWT, RBAC (`SUPER_ADMIN`, `ORG_ADMIN`, `STAFF`, `USER`) y aislamiento estricto por `organization_id`.
- **Core de Torneos Básico (Java):** Creación de torneo básico y registro transaccional de resultados de combate (`Match`).
- **Pipeline Asíncrono (Redis Streams -> Python 3.12 + FastAPI):** Publicación de evento al cerrar un combate en Java, consumo con Consumer Groups y `XACK` en Python, y actualización del **Ranking Elo** dinámico.
- **Fuera de alcance en Hito 1:** Subida de imágenes/PDFs a S3, ticketing/reservas con TTL, generación de QR, matriz completa de matchups, simulador en vivo y vistas avanzadas de frontend.

### HITO 2: Factor Visual, Analítica y Demo
**Objetivo:** Explotar el valor analítico en Python, el almacenamiento de objetos S3/R2 y la experiencia visual en Next.js con datos realistas precargados.
- **Perfiles y Almacenamiento S3/R2:** Directorio de jugadores filtrable y perfiles competitivos con subida de avatares a MinIO/R2, país/equipo y personajes (`Mains`/`Pockets`).
- **Analítica Competitiva Completa (Python):** Cálculo asíncrono de matriz de matchups (% de victoria personaje vs. personaje) y detección de sorpresas (*upsets*).
- **Frontend (Next.js + TypeScript + Tailwind CSS):** Vistas de bracket en vivo (SSE/WebSockets), heatmap de matchups de personajes y fichas individuales de jugador.
- **Seed de Organización Demo (Python):** Script reproducible que precarga una organización completa con jugadores, combates históricos y métricas para demostración inmediata de portfolio.
- **Fuera de alcance en Hito 2:** Venta de entradas, bloqueos de concurrencia con TTL en Redis, webhooks de pago, generación de QR y botón de simulación ronda a ronda en vivo.

### HITO 3: Concurrencia, Ticketing Sandbox y Simulación
**Objetivo:** Completar los flujos de alta concurrencia, generación documental en segundo plano y modo interactivo para reclutadores/evaluadores.
- **Ticketing y Concurrencia (Java + Redis TTL):** Checkout de pases de competidor y entradas de espectador con reserva temporal en Redis (bloqueo con TTL para evitar sobreventa).
- **Pago Sandbox y Procesamiento Asíncrono:** Simulación de webhook de pago (`PENDING` -> `PAID`), emisión de evento por Redis Streams y worker en Python que genera la entrada en PDF/imagen con código QR y la sube a S3/R2.
- **Operativa de Evento y Simulador:** Validación/check-in de entradas para rol `STAFF` y botón de **"Simular Ronda en Vivo"** para ejecutar torneos ronda a ronda frente a un espectador o reclutador.

---

## Protocolo de Verificación antes de Escribir Código
Antes de aceptar cualquier tarea de desarrollo, valida mentalmente:
1. ¿En qué Hito estamos trabajando actualmente?
2. ¿La tarea solicitada pertenece estrictamente a este Hito?
3. ¿Respeta la frontera de responsabilidades entre **Java/Spring Boot** (transaccional, RBAC, brackets, reservas, SSE/WS) y **Python/FastAPI** (consumidor de streams, Elo, matriz de matchups, generación de QR/PDF, seed)?
