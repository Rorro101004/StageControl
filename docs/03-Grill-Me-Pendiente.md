---
tags: [stagecontrol, grill-me, entrevista, completado]
---

# Grill Me — Ronda 1 (Completado y Evaluado)

> Volver al [[00-StageControl-Hub]] | Apuntes: [[PostgreSQL-y-Flyway]], [[Java-SpringBoot-JPA-JWT]], [[Redis-Streams]], [[Python-FastAPI-Worker]]

Respuestas modelo para repasar antes de entrevistas técnicas sobre el **Hito 1**:

1. **Java → PostgreSQL → Redis (Fallo tras `XADD`):**  
   *Problema:* Se genera un **evento fantasma**. El combate hizo *rollback* en `match_sets`, pero Python procesa el mensaje de Redis y actualiza `player_elo_ratings` en PostgreSQL, dejando las tablas analíticas desincronizadas de la fuente de verdad.

2. **Java → PostgreSQL → Redis (Dentro de `@Transactional` sin `AFTER_COMMIT`):**  
   *Dos problemas graves:*  
   - **Agotamiento del pool de conexiones y bloqueos:** Mientras Java espera por red a Redis, mantiene abierta la conexión y los locks de PostgreSQL.  
   - **Acoplamiento de fallos:** Si Redis falla o da timeout, Spring hace *rollback* del combate entero en PostgreSQL aunque el resultado fuera válido.  
   *Solución:* `@TransactionalEventListener(phase = AFTER_COMMIT)`.

3. **Multi-tenancy (JWT):**  
   *Fallo de seguridad:* **Escalada de privilegios entre tenants (*cross-tenant privilege escalation*)**. Un token global con `"role": "ORG_ADMIN"` sin ámbito de organización permitiría al usuario operar como admin en organizaciones ajenas (ej. *Barcelona Majors*).

4. **Multi-tenancy (Diseño + Resolución por petición):**  
   - **Tabla:** **`organization_memberships`** con `(organization_id, user_id, role)` (`'ORG_ADMIN' | 'STAFF'`).  
   - **2 pasos en Java por cada petición HTTP:**  
     1. **Autenticación:** Valida la firma del JWT y extrae `user_id` (si falla → `401 Unauthorized`).  
     2. **Autorización multi-tenant:** Consulta `organization_memberships` para `(organization_id, user_id)` (o verifica `SUPER_ADMIN`). Si no tiene rol en esa organización → `403 Forbidden`.
