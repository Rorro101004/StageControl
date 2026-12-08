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


def _seed_match_parents(
    cur,
    org_id: str,
    tournament_id: str,
    game_id: str,
    owner_id: str,
    set_specs: list[tuple[str, str, str, int]],
    suffix: str,
) -> None:
    cur.execute(
        """
        INSERT INTO organizations (id, slug, name, owner_user_id)
        VALUES (%s, %s, %s, %s)
        """,
        (org_id, f"ana-org-{suffix}", f"Analytics Org {suffix}", owner_id),
    )
    cur.execute(
        """
        INSERT INTO tournaments (id, organization_id, game_id, name, bracket_format, best_of, status)
        VALUES (%s, %s, %s, %s, 'SINGLE_ELIMINATION', 3, 'IN_PROGRESS')
        """,
        (tournament_id, org_id, game_id, f"Analytics Cup {suffix}"),
    )
    for idx, (set_id, p1_id, p2_id, round_num) in enumerate(set_specs, start=1):
        cur.execute(
            """
            INSERT INTO match_sets (
                id, tournament_id, organization_id, bracket_side,
                round_number, match_number, player1_user_id, player2_user_id, status
            )
            VALUES (%s, %s, %s, 'WINNERS', %s, %s, %s, %s, 'COMPLETED')
            """,
            (set_id, tournament_id, org_id, round_num, idx, p1_id, p2_id),
        )


def _cleanup_org_and_users(
    pool: ConnectionPool,
    redis_client: Redis,
    game_id: str,
    org_id: str,
    event_ids: list[str],
    user_ids: list[str],
    extra_redis_keys: list[str],
) -> None:
    for key in extra_redis_keys:
        redis_client.delete(key)
    redis_client.zrem(f"sc:cache:leaderboard:{game_id}:top", *user_ids)
    with pool.connection() as conn:
        with conn.cursor() as cur:
            cur.execute("DELETE FROM upset_alerts WHERE organization_id = %s", (org_id,))
            cur.execute("DELETE FROM elo_history WHERE organization_id = %s", (org_id,))
            cur.execute("DELETE FROM match_sets WHERE organization_id = %s", (org_id,))
            cur.execute("DELETE FROM tournaments WHERE organization_id = %s", (org_id,))
            cur.execute("DELETE FROM organizations WHERE id = %s", (org_id,))
            if event_ids:
                cur.execute("DELETE FROM processed_stream_events WHERE event_id = ANY(%s::uuid[])", (event_ids,))
            cur.execute("DELETE FROM player_elo_ratings WHERE user_id = ANY(%s::uuid[])", (user_ids,))
            cur.execute("DELETE FROM users WHERE id = ANY(%s::uuid[])", (user_ids,))
        conn.commit()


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
    sf6_id = ""

    try:
        with pool.connection() as conn:
            with conn.cursor() as cur:
                cur.execute("SELECT id::text FROM games WHERE slug = 'sf6'")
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
                _seed_match_parents(cur, org_id, tournament_id, sf6_id, p1_id, [(set_id, p1_id, p2_id, 1)], suffix)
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
        if sf6_id:
            _cleanup_org_and_users(
                pool, redis_client, sf6_id, org_id, [event_id], [p1_id, p2_id], [stream, dlq]
            )
        redis_client.close()
        pool.close()


def test_matchups_elo_history_upsets_and_redis_cache() -> None:
    suffix = uuid.uuid4().hex[:8]
    stream = f"sc:stream:test-h2-{suffix}"
    dlq = f"{stream}:dlq"
    group = f"cg-h2-{suffix}"

    p1_id = str(uuid.uuid4())
    p2_id = str(uuid.uuid4())
    org_id = str(uuid.uuid4())
    tournament_id = str(uuid.uuid4())
    set1_id = str(uuid.uuid4())
    set2_id = str(uuid.uuid4())
    event1_id = str(uuid.uuid4())
    event2_id = str(uuid.uuid4())

    pool = ConnectionPool(conninfo=TEST_DB_URL, min_size=1, max_size=3, open=True)
    redis_client = Redis.from_url(TEST_REDIS_URL, decode_responses=True)
    sf6_id = ""
    char_ids: list[str] = []
    prior_matchups: dict[tuple[str, str], tuple[int, int] | None] = {}

    try:
        with pool.connection() as conn:
            with conn.cursor() as cur:
                cur.execute("SELECT id::text FROM games WHERE slug = 'sf6'")
                sf6_id = cur.fetchone()[0]
                cur.execute(
                    "SELECT id::text FROM characters WHERE game_id = %s ORDER BY name ASC LIMIT 3",
                    (sf6_id,),
                )
                char_ids = [r[0] for r in cur.fetchall()]
                assert len(char_ids) == 3
                c1, c2, c3 = char_ids

                for a, b in ((c1, c2), (c2, c1), (c1, c3), (c3, c1), (c1, c1)):
                    cur.execute(
                        """
                        SELECT total_games, wins
                        FROM character_matchups
                        WHERE game_id = %s AND character_id = %s AND opponent_character_id = %s
                        """,
                        (sf6_id, a, b),
                    )
                    row = cur.fetchone()
                    prior_matchups[(a, b)] = (int(row[0]), int(row[1])) if row else None

                cur.execute(
                    """
                    INSERT INTO users (id, email, password_hash, gamer_tag, platform_role)
                    VALUES (%s, %s, 'hash', %s, 'USER'),
                           (%s, %s, 'hash', %s, 'USER')
                    """,
                    (
                        p1_id,
                        f"analytics-h2-p1-{suffix}@stagecontrol.local",
                        f"H2P1_{suffix}",
                        p2_id,
                        f"analytics-h2-p2-{suffix}@stagecontrol.local",
                        f"H2P2_{suffix}",
                    ),
                )
                _seed_match_parents(
                    cur,
                    org_id,
                    tournament_id,
                    sf6_id,
                    p1_id,
                    [(set1_id, p1_id, p2_id, 1), (set2_id, p1_id, p2_id, 2)],
                    suffix,
                )
            conn.commit()

        c1, c2, c3 = char_ids
        consumer = MatchEventsConsumer(
            redis_client=redis_client,
            pool=pool,
            stream=stream,
            dlq=dlq,
            group=group,
            consumer="h2-consumer",
            block_ms=100,
            claim_min_idle_ms=0,
            max_retries=3,
        )
        consumer.ensure_consumer_group()

        # Set 1: no upset (seed 1 beats seed 2), includes one mirror match (c1 vs c1) that must be skipped.
        event1 = {
            "event_id": event1_id,
            "event_type": "MATCH_COMPLETED",
            "schema_version": 1,
            "occurred_at": "2026-12-08T02:00:00Z",
            "organization_id": org_id,
            "payload": {
                "set_id": set1_id,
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
                "games": [
                    {"game_number": 1, "p1_character_id": c1, "p2_character_id": c2, "winner_user_id": p1_id},
                    {"game_number": 2, "p1_character_id": c1, "p2_character_id": c1, "winner_user_id": p1_id},
                ],
            },
        }
        redis_client.delete(f"sc:cache:matchups:{sf6_id}")
        redis_client.xadd(stream, {"payload": json.dumps(event1)})
        assert consumer.consume_once() == 1

        settings = Settings(
            database_url=TEST_DB_URL,
            redis_url=TEST_REDIS_URL,
            match_events_stream=stream,
            match_events_dlq=dlq,
            consumer_group=group,
            start_worker=False,
        )
        with TestClient(create_app(settings)) as client:
            mu_res = client.get(
                f"/api/v1/games/{sf6_id}/matchups",
                headers={"Origin": "http://localhost:3000"},
            )
            assert mu_res.status_code == 200
            assert mu_res.headers.get("access-control-allow-origin") == "http://localhost:3000"
            mu_body = mu_res.json()
            assert len(mu_body["characters"]) == 8

            cells = {(m["character_id"], m["opponent_character_id"]): m for m in mu_body["matchups"]}
            before_c1_c2 = prior_matchups[(c1, c2)] or (0, 0)
            before_c2_c1 = prior_matchups[(c2, c1)] or (0, 0)
            assert cells[(c1, c2)]["total_games"] == before_c1_c2[0] + 1
            assert cells[(c1, c2)]["wins"] == before_c1_c2[1] + 1
            assert cells[(c2, c1)]["total_games"] == before_c2_c1[0] + 1
            assert cells[(c2, c1)]["wins"] == before_c2_c1[1]

            if prior_matchups[(c1, c1)] is None:
                assert (c1, c1) not in cells
            else:
                assert cells[(c1, c1)]["total_games"] == prior_matchups[(c1, c1)][0]

            assert redis_client.ttl(f"sc:cache:matchups:{sf6_id}") > 0

            # Set 2: seed 4 (p2) beats seed 1 (p1) -> upset by seed_gap == 3 + cache invalidation.
            event2 = {
                "event_id": event2_id,
                "event_type": "MATCH_COMPLETED",
                "schema_version": 1,
                "occurred_at": "2026-12-08T02:10:00Z",
                "organization_id": org_id,
                "payload": {
                    "set_id": set2_id,
                    "tournament_id": tournament_id,
                    "game_id": sf6_id,
                    "bracket_side": "WINNERS",
                    "round_number": 2,
                    "best_of": 3,
                    "player1_user_id": p1_id,
                    "player2_user_id": p2_id,
                    "player1_score": 0,
                    "player2_score": 2,
                    "winner_user_id": p2_id,
                    "player1_seed": 1,
                    "player2_seed": 4,
                    "games": [
                        {"game_number": 1, "p1_character_id": c1, "p2_character_id": c3, "winner_user_id": p2_id},
                    ],
                },
            }
            redis_client.xadd(stream, {"payload": json.dumps(event2)})
            assert consumer.consume_once() == 1
            assert redis_client.get(f"sc:cache:matchups:{sf6_id}") is None

            # Leaderboard ZSET matches DB ratings.
            zscore_p2 = redis_client.zscore(f"sc:cache:leaderboard:{sf6_id}:top", p2_id)
            assert zscore_p2 is not None and zscore_p2 > 1184

            hist_res = client.get(f"/api/v1/players/{p2_id}/elo-history", params={"game_id": sf6_id})
            assert hist_res.status_code == 200
            hist_entries = hist_res.json()["entries"]
            assert len(hist_entries) == 2
            assert hist_entries[0]["set_id"] == set2_id
            assert hist_entries[0]["elo_after"] == int(zscore_p2)
            assert hist_entries[1]["set_id"] == set1_id
            assert hist_entries[1]["delta"] == -16

            t_upsets = client.get(f"/api/v1/tournaments/{tournament_id}/upsets")
            assert t_upsets.status_code == 200
            upsets = t_upsets.json()["upsets"]
            assert len(upsets) == 1
            assert upsets[0]["set_id"] == set2_id
            assert upsets[0]["winner_user_id"] == p2_id
            assert upsets[0]["loser_user_id"] == p1_id
            assert upsets[0]["seed_gap"] == 3

            org_upsets = client.get("/api/v1/upsets", params={"organization_id": org_id})
            assert org_upsets.status_code == 200
            assert len(org_upsets.json()["upsets"]) == 1
    finally:
        if sf6_id:
            with pool.connection() as conn:
                with conn.cursor() as cur:
                    for (a, b), prev in prior_matchups.items():
                        if prev is None:
                            cur.execute(
                                """
                                DELETE FROM character_matchups
                                WHERE game_id = %s AND character_id = %s AND opponent_character_id = %s
                                """,
                                (sf6_id, a, b),
                            )
                        else:
                            cur.execute(
                                """
                                UPDATE character_matchups
                                SET total_games = %s, wins = %s
                                WHERE game_id = %s AND character_id = %s AND opponent_character_id = %s
                                """,
                                (prev[0], prev[1], sf6_id, a, b),
                            )
                conn.commit()
            _cleanup_org_and_users(
                pool,
                redis_client,
                sf6_id,
                org_id,
                [event1_id, event2_id],
                [p1_id, p2_id],
                [stream, dlq, f"sc:cache:matchups:{sf6_id}"],
            )
        redis_client.close()
        pool.close()


def test_upset_detected_by_elo_gap_without_seeds() -> None:
    suffix = uuid.uuid4().hex[:8]
    stream = f"sc:stream:test-elo-upset-{suffix}"
    dlq = f"{stream}:dlq"
    group = f"cg-elo-upset-{suffix}"

    p1_id = str(uuid.uuid4())
    p2_id = str(uuid.uuid4())
    org_id = str(uuid.uuid4())
    tournament_id = str(uuid.uuid4())
    set_id = str(uuid.uuid4())
    event_id = str(uuid.uuid4())

    pool = ConnectionPool(conninfo=TEST_DB_URL, min_size=1, max_size=3, open=True)
    redis_client = Redis.from_url(TEST_REDIS_URL, decode_responses=True)
    sf6_id = ""

    try:
        with pool.connection() as conn:
            with conn.cursor() as cur:
                cur.execute("SELECT id::text FROM games WHERE slug = 'sf6'")
                sf6_id = cur.fetchone()[0]
                cur.execute(
                    """
                    INSERT INTO users (id, email, password_hash, gamer_tag, platform_role)
                    VALUES (%s, %s, 'hash', %s, 'USER'),
                           (%s, %s, 'hash', %s, 'USER')
                    """,
                    (
                        p1_id,
                        f"elo-upset-p1-{suffix}@stagecontrol.local",
                        f"EloP1_{suffix}",
                        p2_id,
                        f"elo-upset-p2-{suffix}@stagecontrol.local",
                        f"EloP2_{suffix}",
                    ),
                )
                _seed_match_parents(cur, org_id, tournament_id, sf6_id, p1_id, [(set_id, p1_id, p2_id, 1)], suffix)
                cur.execute(
                    """
                    INSERT INTO player_elo_ratings (user_id, game_id, elo_rating, peak_elo)
                    VALUES (%s, %s, 1350, 1350), (%s, %s, 1200, 1200)
                    """,
                    (p1_id, sf6_id, p2_id, sf6_id),
                )
            conn.commit()

        event = {
            "event_id": event_id,
            "event_type": "MATCH_COMPLETED",
            "schema_version": 1,
            "occurred_at": "2026-12-08T02:20:00Z",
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
                "player1_score": 0,
                "player2_score": 2,
                "winner_user_id": p2_id,
                "player1_seed": None,
                "player2_seed": None,
                "games": [],
            },
        }

        consumer = MatchEventsConsumer(
            redis_client=redis_client,
            pool=pool,
            stream=stream,
            dlq=dlq,
            group=group,
            consumer="elo-upset-consumer",
            block_ms=100,
            claim_min_idle_ms=0,
            max_retries=3,
        )
        consumer.ensure_consumer_group()
        redis_client.xadd(stream, {"payload": json.dumps(event)})
        assert consumer.consume_once() == 1

        with pool.connection() as conn:
            with conn.cursor() as cur:
                cur.execute(
                    """
                    SELECT winner_user_id::text, loser_user_id::text, elo_gap, seed_gap
                    FROM upset_alerts
                    WHERE set_id = %s
                    """,
                    (set_id,),
                )
                row = cur.fetchone()
        assert row == (p2_id, p1_id, 150, 0)
    finally:
        if sf6_id:
            _cleanup_org_and_users(
                pool, redis_client, sf6_id, org_id, [event_id], [p1_id, p2_id], [stream, dlq]
            )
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
