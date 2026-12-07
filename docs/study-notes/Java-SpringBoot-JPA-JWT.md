---
tags: [stagecontrol, study-notes, java, spring-boot, security]
---

# Java 21, Spring Boot 3, JPA y JWT/RBAC

> Parte de [[02-Stack-Hito-1]] | Esquema completo en [[architecture]]

## Responsabilidad en StageControl
Es la **puerta principal y autoridad transaccional**: login, registro, organizaciones, permisos, creación de torneos **Single Elimination**, avance de brackets y registro de resultados de combates.

## Conceptos Clave
- **API REST (hacia afuera):** Puerta HTTP/JSON por la que habla el frontend con el backend.
- **JPA / Hibernate (ORM — hacia adentro):** Traduce clases Java a tablas de [[PostgreSQL-y-Flyway]] y gestiona transacciones (`@Transactional`).
- **JWT (*JSON Web Token*):** "Pulsera" firmada criptográficamente (stateless) que identifica al usuario (`user_id` y `platform_role`) en cada petición.
- **RBAC Híbrido:** Un usuario es global en la plataforma, pero sus roles de administración (`ORG_ADMIN`, `STAFF`) dependen de cada organización y se validan consultando `organization_memberships` por `organization_id`.

## Conexión con el resto del sistema
Al confirmar un combate en PostgreSQL, dispara un evento `MATCH_COMPLETED` hacia [[Redis-Streams]] usando `@TransactionalEventListener(phase = AFTER_COMMIT)`.

Relacionado con: [[03-Grill-Me-Pendiente]]
