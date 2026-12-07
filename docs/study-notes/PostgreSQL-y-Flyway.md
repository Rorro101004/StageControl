---
tags: [stagecontrol, study-notes, postgres, flyway]
---

# PostgreSQL y Flyway

> Parte de [[02-Stack-Hito-1]] | Esquema completo en [[architecture]]

## ¿Qué hacen en StageControl?
- **PostgreSQL 16 (en Docker local / Neon en cloud):** Es la base de datos relacional donde viven todos los datos persistentes (usuarios, organizaciones, torneos, combates y rankings).
- **Flyway:** Es el "Git de tu base de datos". En lugar de crear tablas a mano, guardamos scripts SQL numerados (`V1__init_hito1.sql`, etc.). Cuando arranca [[Java-SpringBoot-JPA-JWT]], Flyway aplica automáticamente los scripts pendientes.

## Patrones Clave para Entrevistas
1. **Claves foráneas compuestas anti-fuga:** `(tournament_id, organization_id)` en `tournament_participants` y `match_sets` impide a nivel de base de datos mezclar registros de dos organizaciones distintas.
2. **Propiedad exclusiva de escritura:** Java y Python comparten PostgreSQL, pero nunca escriben en las mismas tablas.
3. **Transacciones (`@Transactional` + `AFTER_COMMIT`):** Solo enviamos eventos a [[Redis-Streams]] después de que PostgreSQL confirme el `COMMIT`.

Relacionado con: [[03-Grill-Me-Pendiente]]
