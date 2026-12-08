"""PostgreSQL persistence for stream idempotency, Elo, matchups, and upset analytics."""

from datetime import datetime, timezone
from typing import Any
from uuid import UUID, uuid4

from psycopg import Connection
from psycopg_pool import ConnectionPool

from app.elo import calculate_elo

DEFAULT_UPSET_MIN_ELO_GAP = 100
DEFAULT_UPSET_MIN_SEED_GAP = 2


def _parse_occurred_at(raw: Any) -> datetime:
    if isinstance(raw, str) and raw.strip():
        return datetime.fromisoformat(raw.replace("Z", "+00:00"))
    return datetime.now(timezone.utc)


def process_match_completed(
    conn: Connection[Any],
    event: dict[str, Any],
    stream_name: str,
    upset_min_elo_gap: int = DEFAULT_UPSET_MIN_ELO_GAP,
    upset_min_seed_gap: int = DEFAULT_UPSET_MIN_SEED_GAP,
) -> dict[str, Any] | None:
    """Apply a MATCH_COMPLETED event idempotently; return summary dict or None if duplicate."""
    event_id = str(UUID(str(event["event_id"])))
    event_type = event.get("event_type")
    if event_type != "MATCH_COMPLETED":
        raise ValueError(f"Unsupported event_type: {event_type}")

    organization_id = str(UUID(str(event["organization_id"])))
    occurred_at = _parse_occurred_at(event.get("occurred_at"))

    payload = event["payload"]
    set_id = str(UUID(str(payload["set_id"])))
    tournament_id = str(UUID(str(payload["tournament_id"])))
    game_id = str(UUID(str(payload["game_id"])))
    p1_id = str(UUID(str(payload["player1_user_id"])))
    p2_id = str(UUID(str(payload["player2_user_id"])))
    winner_id = str(UUID(str(payload["winner_user_id"])))

    if p1_id == p2_id:
        raise ValueError("player1_user_id and player2_user_id must differ")
    if winner_id not in (p1_id, p2_id):
        raise ValueError("winner_user_id must match one of the set players")

    loser_id = p2_id if winner_id == p1_id else p1_id

    # Aggregate non-mirror character matchups before opening DB writes.
    matchup_deltas: dict[tuple[str, str], list[int]] = {}
    for game in payload.get("games") or []:
        p1_char = str(UUID(str(game["p1_character_id"])))
        p2_char = str(UUID(str(game["p2_character_id"])))
        game_winner = str(UUID(str(game["winner_user_id"])))
        if game_winner not in (p1_id, p2_id):
            raise ValueError("game winner_user_id must match one of the set players")
        if p1_char == p2_char:
            continue
        p1_won_game = 1 if game_winner == p1_id else 0
        for char_id, opp_id, won in (
            (p1_char, p2_char, p1_won_game),
            (p2_char, p1_char, 1 - p1_won_game),
        ):
            acc = matchup_deltas.setdefault((char_id, opp_id), [0, 0])
            acc[0] += 1
            acc[1] += won

    with conn.transaction():
        with conn.cursor() as cur:
            cur.execute(
                """
                INSERT INTO processed_stream_events (event_id, stream_name, event_type)
                VALUES (%s, %s, %s)
                ON CONFLICT (event_id) DO NOTHING
                RETURNING event_id
                """,
                (event_id, stream_name, event_type),
            )
            if cur.fetchone() is None:
                return None

            cur.execute(
                """
                INSERT INTO player_elo_ratings (user_id, game_id)
                VALUES (%s, %s), (%s, %s)
                ON CONFLICT (user_id, game_id) DO NOTHING
                """,
                (p1_id, game_id, p2_id, game_id),
            )

            # Lock both player rows in deterministic UUID order to prevent deadlocks.
            cur.execute(
                """
                SELECT user_id::text, elo_rating
                FROM player_elo_ratings
                WHERE game_id = %s AND user_id IN (%s, %s)
                ORDER BY user_id
                FOR UPDATE
                """,
                (game_id, p1_id, p2_id),
            )
            ratings = {row[0]: int(row[1]) for row in cur.fetchall()}

            old_p1 = ratings[p1_id]
            old_p2 = ratings[p2_id]
            new_p1, new_p2 = calculate_elo(old_p1, old_p2, a_won=(winner_id == p1_id))

            cur.executemany(
                """
                UPDATE player_elo_ratings
                SET elo_rating = %s,
                    matches_played = matches_played + 1,
                    wins = wins + %s,
                    losses = losses + %s,
                    peak_elo = GREATEST(peak_elo, %s),
                    updated_at = NOW()
                WHERE user_id = %s AND game_id = %s
                """,
                [
                    (
                        new_p1,
                        1 if winner_id == p1_id else 0,
                        0 if winner_id == p1_id else 1,
                        new_p1,
                        p1_id,
                        game_id,
                    ),
                    (
                        new_p2,
                        1 if winner_id == p2_id else 0,
                        0 if winner_id == p2_id else 1,
                        new_p2,
                        p2_id,
                        game_id,
                    ),
                ],
            )

            cur.executemany(
                """
                INSERT INTO elo_history (
                    id, user_id, game_id, set_id, organization_id,
                    elo_before, elo_after, delta, recorded_at
                )
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
                ON CONFLICT (user_id, set_id) DO NOTHING
                """,
                [
                    (
                        str(uuid4()),
                        p1_id,
                        game_id,
                        set_id,
                        organization_id,
                        old_p1,
                        new_p1,
                        new_p1 - old_p1,
                        occurred_at,
                    ),
                    (
                        str(uuid4()),
                        p2_id,
                        game_id,
                        set_id,
                        organization_id,
                        old_p2,
                        new_p2,
                        new_p2 - old_p2,
                        occurred_at,
                    ),
                ],
            )

            if matchup_deltas:
                # Deterministic key order avoids lock inversion across concurrent updates.
                matchup_rows = [
                    (game_id, char_id, opp_id, counts[0], counts[1])
                    for (char_id, opp_id), counts in sorted(matchup_deltas.items())
                ]
                cur.executemany(
                    """
                    INSERT INTO character_matchups (
                        game_id, character_id, opponent_character_id,
                        total_games, wins, updated_at
                    )
                    VALUES (%s, %s, %s, %s, %s, NOW())
                    ON CONFLICT (game_id, character_id, opponent_character_id)
                    DO UPDATE SET
                        total_games = character_matchups.total_games + EXCLUDED.total_games,
                        wins = character_matchups.wins + EXCLUDED.wins,
                        updated_at = NOW()
                    """,
                    matchup_rows,
                )

            winner_elo_before = old_p1 if winner_id == p1_id else old_p2
            loser_elo_before = old_p2 if winner_id == p1_id else old_p1
            elo_gap = max(0, loser_elo_before - winner_elo_before)

            p1_seed = payload.get("player1_seed")
            p2_seed = payload.get("player2_seed")
            if p1_seed is not None and p2_seed is not None:
                winner_seed = int(p1_seed) if winner_id == p1_id else int(p2_seed)
                loser_seed = int(p2_seed) if winner_id == p1_id else int(p1_seed)
                seed_gap = max(0, winner_seed - loser_seed)
            else:
                seed_gap = 0

            upset_detected = elo_gap >= upset_min_elo_gap or seed_gap >= upset_min_seed_gap
            if upset_detected:
                cur.execute(
                    """
                    INSERT INTO upset_alerts (
                        id, organization_id, tournament_id, set_id,
                        winner_user_id, loser_user_id, elo_gap, seed_gap, detected_at
                    )
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s)
                    ON CONFLICT (set_id) DO NOTHING
                    """,
                    (
                        str(uuid4()),
                        organization_id,
                        tournament_id,
                        set_id,
                        winner_id,
                        loser_id,
                        elo_gap,
                        seed_gap,
                        occurred_at,
                    ),
                )

    return {
        "game_id": game_id,
        "p1_id": p1_id,
        "new_p1": new_p1,
        "p2_id": p2_id,
        "new_p2": new_p2,
        "has_matchup_updates": bool(matchup_deltas),
        "upset_detected": upset_detected,
    }


def get_leaderboard(pool: ConnectionPool, game_id: UUID, limit: int = 50) -> list[dict[str, Any]]:
    """Return top players by Elo for a given game."""
    with pool.connection() as conn:
        with conn.cursor() as cur:
            cur.execute(
                """
                SELECT r.user_id::text, u.gamer_tag, r.elo_rating, r.matches_played,
                       r.wins, r.losses, r.peak_elo, r.updated_at
                FROM player_elo_ratings r
                JOIN users u ON u.id = r.user_id
                WHERE r.game_id = %s
                ORDER BY r.elo_rating DESC, r.wins DESC, r.user_id ASC
                LIMIT %s
                """,
                (str(game_id), limit),
            )
            rows = cur.fetchall()

    return [
        {
            "user_id": row[0],
            "gamer_tag": row[1],
            "elo_rating": row[2],
            "matches_played": row[3],
            "wins": row[4],
            "losses": row[5],
            "peak_elo": row[6],
            "updated_at": row[7].isoformat(),
        }
        for row in rows
    ]


def get_character_matchups(pool: ConnectionPool, game_id: UUID) -> dict[str, Any]:
    """Return character roster and pairwise win-rate matrix cells for a game."""
    with pool.connection() as conn:
        with conn.cursor() as cur:
            cur.execute(
                """
                SELECT id::text, slug, name
                FROM characters
                WHERE game_id = %s
                ORDER BY name ASC
                """,
                (str(game_id),),
            )
            characters = [
                {"id": row[0], "slug": row[1], "name": row[2]}
                for row in cur.fetchall()
            ]

            cur.execute(
                """
                SELECT m.character_id::text, c1.slug, c1.name,
                       m.opponent_character_id::text, c2.slug, c2.name,
                       m.total_games, m.wins, m.updated_at
                FROM character_matchups m
                JOIN characters c1 ON c1.id = m.character_id
                JOIN characters c2 ON c2.id = m.opponent_character_id
                WHERE m.game_id = %s
                ORDER BY c1.name ASC, c2.name ASC
                """,
                (str(game_id),),
            )
            cells = [
                {
                    "character_id": row[0],
                    "character_slug": row[1],
                    "character_name": row[2],
                    "opponent_character_id": row[3],
                    "opponent_character_slug": row[4],
                    "opponent_character_name": row[5],
                    "total_games": row[6],
                    "wins": row[7],
                    "win_rate": round(row[7] / row[6], 4) if row[6] > 0 else 0.0,
                    "updated_at": row[8].isoformat(),
                }
                for row in cur.fetchall()
            ]

    return {
        "game_id": str(game_id),
        "characters": characters,
        "matchups": cells,
    }


def get_player_elo_history(
    pool: ConnectionPool,
    user_id: UUID,
    game_id: UUID | None = None,
    limit: int = 50,
) -> list[dict[str, Any]]:
    """Return recent Elo history entries for a player, optionally filtered by game."""
    clauses = ["h.user_id = %s"]
    params: list[Any] = [str(user_id)]
    if game_id is not None:
        clauses.append("h.game_id = %s")
        params.append(str(game_id))
    params.append(limit)

    with pool.connection() as conn:
        with conn.cursor() as cur:
            cur.execute(
                f"""
                SELECT h.id::text, h.game_id::text, g.slug, h.set_id::text,
                       h.organization_id::text, h.elo_before, h.elo_after,
                       h.delta, h.recorded_at
                FROM elo_history h
                JOIN games g ON g.id = h.game_id
                WHERE {' AND '.join(clauses)}
                ORDER BY h.recorded_at DESC, h.id ASC
                LIMIT %s
                """,
                tuple(params),
            )
            rows = cur.fetchall()

    return [
        {
            "id": row[0],
            "game_id": row[1],
            "game_slug": row[2],
            "set_id": row[3],
            "organization_id": row[4],
            "elo_before": row[5],
            "elo_after": row[6],
            "delta": row[7],
            "recorded_at": row[8].isoformat(),
        }
        for row in rows
    ]


def get_upset_alerts(
    pool: ConnectionPool,
    tournament_id: UUID | None = None,
    organization_id: UUID | None = None,
    limit: int = 50,
) -> list[dict[str, Any]]:
    """Return detected upset alerts with winner/loser gamer tags and tournament name."""
    clauses: list[str] = []
    params: list[Any] = []
    if tournament_id is not None:
        clauses.append("u.tournament_id = %s")
        params.append(str(tournament_id))
    if organization_id is not None:
        clauses.append("u.organization_id = %s")
        params.append(str(organization_id))
    where_sql = f"WHERE {' AND '.join(clauses)}" if clauses else ""
    params.append(limit)

    with pool.connection() as conn:
        with conn.cursor() as cur:
            cur.execute(
                f"""
                SELECT u.id::text, u.organization_id::text, u.tournament_id::text,
                       t.name, t.game_id::text, u.set_id::text,
                       u.winner_user_id::text, w.gamer_tag,
                       u.loser_user_id::text, l.gamer_tag,
                       u.elo_gap, u.seed_gap, u.detected_at
                FROM upset_alerts u
                JOIN tournaments t
                  ON t.id = u.tournament_id AND t.organization_id = u.organization_id
                JOIN users w ON w.id = u.winner_user_id
                JOIN users l ON l.id = u.loser_user_id
                {where_sql}
                ORDER BY u.detected_at DESC, u.id ASC
                LIMIT %s
                """,
                tuple(params),
            )
            rows = cur.fetchall()

    return [
        {
            "id": row[0],
            "organization_id": row[1],
            "tournament_id": row[2],
            "tournament_name": row[3],
            "game_id": row[4],
            "set_id": row[5],
            "winner_user_id": row[6],
            "winner_gamer_tag": row[7],
            "loser_user_id": row[8],
            "loser_gamer_tag": row[9],
            "elo_gap": row[10],
            "seed_gap": row[11],
            "detected_at": row[12].isoformat(),
        }
        for row in rows
    ]
