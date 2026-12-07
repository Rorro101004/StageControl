# StageControl — Arquitectura del Sistema y Contratos de Datos

> **Documento de referencia técnica (Fase 0)** | Hub: [[00-StageControl-Hub]] | Roadmap: [[01-Roadmap-Hitos]] | Stack H1: [[02-Stack-Hito-1]]  
> Este documento recoge la visión, decisiones de dominio cerradas, esquema relacional de PostgreSQL, topología de Redis y contratos de eventos para **StageControl**, una plataforma SaaS Multi-tenant de gestión de torneos, ticketing sandbox y analítica competitiva para la escena FGC (*Fighting Game Community*).

---

## 1. Visión y Restricción Zero-Cost

- **Core Transaccional y Tiempo Real:** Java 21 + Spring Boot 3.
- **Motor Analítico, Workers Asíncronos y Seed:** Python 3.12 + FastAPI.
- **Base de Datos Relacional:** PostgreSQL 16 (Local en Docker / **Neon** en Cloud).
- **Mensajería, Concurrencia y Caché:** Redis 7 (Local en Docker / **Upstash** en Cloud).
- **Almacenamiento de Objetos S3:** MinIO (Local en Docker) / **Cloudflare R2** (Cloud).
- **Frontend:** Next.js + TypeScript + Tailwind CSS (Vercel / Cloudflare Pages).
- **Contenedores y CI/CD:** Docker Compose multi-etapa y GitHub Actions.

---

## 2. Reglas de Dominio Cerradas (Decisiones Arquitectónicas)

1. **Identidad y Multi-tenancy (Modelo Híbrido):**
   - Los usuarios/jugadores (`users`), sus perfiles competitivos y su **Ranking Elo** son globales en la plataforma (un jugador puede competir en torneos de distintas organizaciones).
   - Las organizaciones, roles administrativos (`ORG_ADMIN`, `STAFF`), torneos, brackets y ventas de entradas están estrictamente aislados por `organization_id`.
   - Para soportar este modelo híbrido, los roles por organización residen en `organization_memberships` y no en `users`.
2. **Formato de Bracket:**
   - **Hito 1:** `SINGLE_ELIMINATION` puro para validar el flujo distribuido Java -> Redis Streams -> Python.
   - **Hito 2:** `DOUBLE_ELIMINATION` (Winners Bracket, Losers Bracket y Grand Finals con posible *reset*).
3. **Granularidad de Combates:**
   - Cada `match_set` registra el marcador global y contiene el detalle de cada `match_game` individual (personaje P1, personaje P2 y ganador del juego) para modelar *counterpicks* reales en la matriz de matchups.
   - En el Hito 1 se envía al menos 1 juego por defecto para simplificar las pruebas.
4. **Propiedad Exclusiva de Escritura en PostgreSQL:**
   - **Java (RW):** `organizations`, `users`, `organization_memberships`, `games`, `characters`, `tournaments`, `tournament_participants`, `match_sets`, `match_games`, *(H2)* `player_profiles`, `player_characters`, *(H3)* `ticket_types`, `ticket_orders`, `tickets`.
   - **Python (RW):** `player_elo_ratings`, `processed_stream_events`, *(H2)* `elo_history`, `character_matchups`, `upset_alerts`, *(H3)* `ticket_assets`.
   - Cada servicio tiene acceso de solo lectura (`SELECT`) sobre las tablas del otro en runtime.
5. **Catálogo Maestro Global:**
   - `games` y `characters` son globales y gestionados por `SUPER_ADMIN`, precargados inicialmente con *Street Fighter 6* y *Street Fighter IV*.

---

## 3. Esquema Relacional PostgreSQL

Todas las entidades principales usan `UUID` como clave primaria. El Elo se indexa por `(user_id, game_id)` para no mezclar ratings entre distintos títulos.

### 3.1. Tablas Activas en HITO 1

#### Identidad Global y Catálogo (Java RW)
- **`users`**: `id (UUID PK)`, `email (UNIQUE)`, `password_hash`, `gamer_tag (UNIQUE)`, `platform_role ('SUPER_ADMIN' | 'USER')`, `created_at`.
- **`games`**: `id (UUID PK)`, `slug (UNIQUE)`, `name`, `is_active`.
- **`characters`**: `id (UUID PK)`, `game_id (FK -> games.id)`, `slug`, `name`. *Unique `(game_id, slug)`*.

#### Multi-tenancy y Torneos (Java RW)
- **`organizations`**: `id (UUID PK)`, `slug (UNIQUE)`, `name`, `owner_user_id (FK -> users.id)`, `created_at`.
- **`organization_memberships`**: `id (UUID PK)`, `organization_id (FK)`, `user_id (FK)`, `role ('ORG_ADMIN' | 'STAFF')`, `created_at`. *Unique `(organization_id, user_id)`*.
- **`tournaments`**: `id (UUID PK)`, `organization_id (FK)`, `game_id (FK)`, `name`, `bracket_format ('SINGLE_ELIMINATION' | 'DOUBLE_ELIMINATION')`, `best_of`, `status ('DRAFT' | 'REGISTRATION' | 'IN_PROGRESS' | 'COMPLETED')`, `starts_at`, `created_at`. *Unique `(id, organization_id)`*.
- **`tournament_participants`**: `id (UUID PK)`, `tournament_id`, `organization_id`, `user_id (FK)`, `seed_number`, `checked_in`, `registered_at`. *FK compuesta `(tournament_id, organization_id)` -> `tournaments(id, organization_id)`*. *Unique `(tournament_id, user_id)`*.
- **`match_sets`**: `id (UUID PK)`, `tournament_id`, `organization_id`, `bracket_side ('WINNERS' | 'LOSERS' | 'GRAND_FINALS')`, `round_number`, `match_number`, `player1_user_id (FK nullable)`, `player2_user_id (FK nullable)`, `player1_score`, `player2_score`, `winner_user_id (FK nullable)`, `status ('PENDING' | 'READY' | 'IN_PROGRESS' | 'COMPLETED')`, `next_winner_set_id (FK nullable)`, `next_winner_slot (1 | 2)`, `next_loser_set_id (nullable, H2)`, `next_loser_slot (nullable, H2)`, `completed_at`. *FK compuesta `(tournament_id, organization_id)`*.
- **`match_games`**: `id (UUID PK)`, `set_id (FK -> match_sets.id)`, `organization_id`, `game_number`, `p1_character_id (FK)`, `p2_character_id (FK)`, `winner_user_id (FK)`. *Unique `(set_id, game_number)`*.

#### Analítica e Idempotencia (Python RW)
- **`player_elo_ratings`**: `user_id (FK)`, `game_id (FK)`, `elo_rating (default 1200)`, `matches_played`, `wins`, `losses`, `peak_elo`, `updated_at`. *PK compuesta `(user_id, game_id)`*.
- **`processed_stream_events`**: `event_id (UUID PK)`, `stream_name`, `event_type`, `processed_at`.

### 3.2. Tablas Diferidas a HITO 2
- **Java RW:** `player_profiles` (`user_id`, `country_code`, `team_tag`, `bio`, `avatar_object_key`, `updated_at`), `player_characters` (`user_id`, `game_id`, `character_id`, `affinity`), y columna `stream_embed_url` en `tournaments`.
- **Python RW:** `elo_history` (`id`, `user_id`, `game_id`, `set_id`, `organization_id`, `elo_before`, `elo_after`, `delta`, `recorded_at`), `character_matchups` (`game_id`, `character_id`, `opponent_character_id`, `total_games`, `wins`, `updated_at`), `upset_alerts` (`id`, `organization_id`, `tournament_id`, `set_id`, `winner_user_id`, `loser_user_id`, `elo_gap`, `seed_gap`, `detected_at`).

### 3.3. Tablas Diferidas a HITO 3
- **Java RW:** `ticket_types`, `ticket_orders` (`idempotency_key`, `status`, `expires_at`), `tickets` (`ticket_code`, `status`, `checked_in_at`, `checked_in_by_user_id`).
- **Python RW:** `ticket_assets` (`ticket_id PK/FK`, `organization_id`, `s3_bucket`, `s3_object_key`, `content_type`, `generated_at`).

---

## 4. Topología de Redis (Streams, Concurrencia y Caché)

- **Hito 1 — Streams:**
  - Stream: `sc:stream:match-events`
  - Consumer Group: `cg-analytics-worker`
  - Lectura Zero-Cost Upstash: `XREADGROUP GROUP cg-analytics-worker <consumer-id> COUNT 20 BLOCK 5000 STREAMS sc:stream:match-events >`
  - Recuperación: `XAUTOCLAIM` sobre mensajes pendientes (`> 30_000 ms`). Tras 3 reintentos fallidos -> `sc:stream:match-events:dlq` + `XACK`.
- **Hito 2 — Caché y Tiempo Real:**
  - `sc:cache:matchups:{gameId}` (TTL `300s`), `sc:cache:leaderboard:{gameId}:top` (`ZSET`), `sc:pubsub:org:{orgId}:tournament:{tournamentId}`.
- **Hito 3 — Ticketing y Concurrencia:**
  - `sc:inv:ticket-type:{ticketTypeId}:available` + `sc:hold:order:{orderId}` (`TTL = 600s`) mediante **script Lua atómico**.
  - Stream: `sc:stream:ticket-events` (Consumer Group: `cg-ticket-pdf-worker`, DLQ: `sc:stream:ticket-events:dlq`).

---

## 5. Contratos JSON de Eventos

Cada mensaje en Redis Streams contiene el campo `payload` con el siguiente formato JSON:

### `MATCH_COMPLETED` (`sc:stream:match-events` — Activo desde Hito 1)
```json
{
  "event_id": "01932a10-7b4c-7000-8000-112233445566",
  "event_type": "MATCH_COMPLETED",
  "schema_version": 1,
  "occurred_at": "2026-11-14T03:55:00Z",
  "organization_id": "a1b2c3d4-0000-4000-8000-000000000001",
  "payload": {
    "set_id": "f47ac10b-58cc-4372-a567-0e02b2c3d479",
    "tournament_id": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
    "game_id": "2c5ea4c0-4067-11e9-8bad-9b1deb4d3b7d",
    "bracket_side": "WINNERS",
    "round_number": 1,
    "best_of": 3,
    "player1_user_id": "11111111-1111-4111-8111-111111111111",
    "player2_user_id": "22222222-2222-4222-8222-222222222222",
    "player1_score": 2,
    "player2_score": 1,
    "winner_user_id": "11111111-1111-4111-8111-111111111111",
    "player1_seed": 1,
    "player2_seed": 8,
    "games": [
      {
        "game_number": 1,
        "p1_character_id": "c0000001-0000-4000-8000-000000000001",
        "p2_character_id": "c0000002-0000-4000-8000-000000000002",
        "winner_user_id": "11111111-1111-4111-8111-111111111111"
      }
    ]
  }
}
```

### `TICKET_ORDER_PAID` (`sc:stream:ticket-events` — Diferido a Hito 3)
```json
{
  "event_id": "01932a15-9c12-7000-8000-998877665544",
  "event_type": "TICKET_ORDER_PAID",
  "schema_version": 1,
  "occurred_at": "2026-11-14T04:10:00Z",
  "organization_id": "a1b2c3d4-0000-4000-8000-000000000001",
  "payload": {
    "order_id": "550e8400-e29b-41d4-a716-446655440000",
    "tournament_id": "9b1deb4d-3b7d-4bad-9bdd-2b0d7b3dcb6d",
    "tournament_name": "StageControl Open SF6",
    "user_id": "11111111-1111-4111-8111-111111111111",
    "buyer_gamer_tag": "Tokido_Demo",
    "tickets": [
      {
        "ticket_id": "7c9e6679-7425-40de-944b-e07fc1f90ae7",
        "ticket_code": "3fa85f64-5717-4562-b3fc-2c963f66afa6",
        "ticket_type_name": "Competitor Pass",
        "ticket_kind": "COMPETITOR"
      }
    ]
  }
}
```
