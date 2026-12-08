"""PostgreSQL persistence for stream idempotency and Elo leaderboards."""

from typing import Any
from uuid import UUID

from psycopg import Connection
from psycopg_pool import ConnectionPool

from app.elo import calculate_elo


def process_match_completed(conn: Connection[Any], event: dict[str, Any], stream_name: str) -> bool:
    """Apply a MATCH_COMPLETED event idempotently; return False if already processed."""
    event_id = str(UUID(str(event["event_id"])))
    event_type = event.get("event_type")
    if event_type != "MATCH_COMPLETED":
        raise ValueError(f"Unsupported event_type: {event_type}")

    payload = event["payload"]
    game_id = str(UUID(str(payload["game_id"])))
    p1_id = str(UUID(str(payload["player1_user_id"])))
    p2_id = str(UUID(str(payload["player2_user_id"])))
    winner_id = str(UUID(str(payload["winner_user_id"])))

    if p1_id == p2_id:
        raise ValueError("player1_user_id and player2_user_id must differ")
    if winner_id not in (p1_id, p2_id):
        raise ValueError("winner_user_id must match one of the set players")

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
                return False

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

            new_p1, new_p2 = calculate_elo(ratings[p1_id], ratings[p2_id], a_won=(winner_id == p1_id))
            updates = [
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
            ]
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
                updates,
            )

    return True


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
