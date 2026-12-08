import json
import uuid

from fastapi.testclient import TestClient
from psycopg_pool import ConnectionPool
from redis import Redis

from app.config import Settings
from app.elo import calculate_elo
from app.main import create_app
from app.worker import MatchEventsConsumer

TEST_DB_URL = "postgresql://stagecontrol:stagecontrol_dev_pass@localhost:5432/stagecontrol"
TEST_REDIS_URL = "redis://localhost:6379/0"


def test_calculate_elo_symmetric_and_upset() -> None:
    winner, loser = calculate_elo(1200, 1200, a_won=True)
    assert (winner, loser) == (1216, 1184)

    upset_winner, upset_loser = calculate_elo(1000, 1400, a_won=True)
    assert upset_winner - 1000 > 16
    assert 1400 - upset_loser == upset_winner - 1000


def test_consumer_processes_match_idempotently_and_serves_leaderboard() -> None:
    suffix = uuid.uuid4().hex[:8]
    stream = f"sc:stream:test-match-events-{suffix}"
    dlq = f"{stream}:dlq"
    group = f"cg-test-{suffix}"

    p1_id = str(uuid.uuid4())
    p2_id = str(uuid.uuid4())
    event_id = str(uuid.uuid4())
    set_id = str(uuid.uuid4())
    tournament_id = str(uuid.uuid4())
    org_id = str(uuid.uuid4())

    pool = ConnectionPool(conninfo=TEST_DB_URL, min_size=1, max_size=3, open=True)
    redis_client = Redis.from_url(TEST_REDIS_URL, decode_responses=True)

    try:
        with pool.connection() as conn:
            with conn.cursor() as cur:
                cur.execute(
                    "SELECT id::text FROM games WHERE slug = 'sf6'"
                )
                sf6_id = cur.fetchone()[0]
                cur.execute(
                    """
                    INSERT INTO users (id, email, password_hash, gamer_tag, platform_role)
                    VALUES (%s, %s, 'hash', %s, 'USER'),
                           (%s, %s, 'hash', %s, 'USER')
                    """,
                    (
                        p1_id,
                        f"analytics-test-p1-{suffix}@stagecontrol.local",
                        f"AnaP1_{suffix}",
                        p2_id,
                        f"analytics-test-p2-{suffix}@stagecontrol.local",
                        f"AnaP2_{suffix}",
                    ),
                )
            conn.commit()

        event = {
            "event_id": event_id,
            "event_type": "MATCH_COMPLETED",
            "schema_version": 1,
            "occurred_at": "2026-12-08T01:50:00Z",
            "organization_id": org_id,
            "payload": {
                "set_id": set_id,
                "tournament_id": tournament_id,
                "game_id": sf6_id,
                "bracket_side": "WINNERS",
                "round_number": 1,
                "best_of": 3,
                "player1_user_id": p1_id,
                "player2_user_id": p2_id,
                "player1_score": 2,
                "player2_score": 0,
                "winner_user_id": p1_id,
                "player1_seed": 1,
                "player2_seed": 2,
                "games": [],
            },
        }

        consumer = MatchEventsConsumer(
            redis_client=redis_client,
            pool=pool,
            stream=stream,
            dlq=dlq,
            group=group,
            consumer="test-consumer",
            block_ms=100,
            claim_min_idle_ms=0,
            max_retries=3,
        )
        consumer.ensure_consumer_group()

        redis_client.xadd(stream, {"payload": json.dumps(event)})
        assert consumer.consume_once() == 1
        assert redis_client.xpending(stream, group)["pending"] == 0

        # Re-delivering the same event_id must be ignored by idempotency check.
        redis_client.xadd(stream, {"payload": json.dumps(event)})
        assert consumer.consume_once() == 1
        assert redis_client.xpending(stream, group)["pending"] == 0

        with pool.connection() as conn:
            with conn.cursor() as cur:
                cur.execute(
                    """
                    SELECT user_id::text, elo_rating, matches_played, wins, losses, peak_elo
                    FROM player_elo_ratings
                    WHERE game_id = %s AND user_id IN (%s, %s)
                    """,
                    (sf6_id, p1_id, p2_id),
                )
                rows = {r[0]: r[1:] for r in cur.fetchall()}

        assert rows[p1_id] == (1216, 1, 1, 0, 1216)
        assert rows[p2_id] == (1184, 1, 0, 1, 1200)

        settings = Settings(
            database_url=TEST_DB_URL,
            redis_url=TEST_REDIS_URL,
            match_events_stream=stream,
            match_events_dlq=dlq,
            consumer_group=group,
            start_worker=False,
        )
        with TestClient(create_app(settings)) as client:
            health_res = client.get("/health")
            assert health_res.status_code == 200
            assert health_res.json() == {"status": "ok"}

            lb_res = client.get(f"/api/v1/leaderboards/{sf6_id}")
            assert lb_res.status_code == 200
            entries = lb_res.json()["entries"]
            ids = [e["user_id"] for e in entries]
            assert ids.index(p1_id) < ids.index(p2_id)
    finally:
        redis_client.delete(stream, dlq)
        with pool.connection() as conn:
            with conn.cursor() as cur:
                cur.execute("DELETE FROM processed_stream_events WHERE event_id = %s", (event_id,))
                cur.execute("DELETE FROM player_elo_ratings WHERE user_id IN (%s, %s)", (p1_id, p2_id))
                cur.execute("DELETE FROM users WHERE id IN (%s, %s)", (p1_id, p2_id))
            conn.commit()
        redis_client.close()
        pool.close()


def test_consumer_routes_poison_pill_to_dlq() -> None:
    suffix = uuid.uuid4().hex[:8]
    stream = f"sc:stream:test-dlq-{suffix}"
    dlq = f"{stream}:dlq"
    group = f"cg-dlq-{suffix}"

    pool = ConnectionPool(conninfo=TEST_DB_URL, min_size=1, max_size=2, open=True)
    redis_client = Redis.from_url(TEST_REDIS_URL, decode_responses=True)

    try:
        consumer = MatchEventsConsumer(
            redis_client=redis_client,
            pool=pool,
            stream=stream,
            dlq=dlq,
            group=group,
            consumer="dlq-consumer",
            block_ms=100,
            claim_min_idle_ms=0,
            max_retries=1,
        )
        consumer.ensure_consumer_group()

        redis_client.xadd(stream, {"payload": "{not-valid-json"})
        assert consumer.consume_once() == 1
        assert redis_client.xpending(stream, group)["pending"] == 0

        dlq_entries = redis_client.xrange(dlq)
        assert len(dlq_entries) == 1
        assert dlq_entries[0][1]["payload"] == "{not-valid-json"
        assert "error" in dlq_entries[0][1]
    finally:
        redis_client.delete(stream, dlq)
        redis_client.close()
        pool.close()
