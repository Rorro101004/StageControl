import random
import struct
import uuid

import psycopg

from app.config import Settings
from app.seed_demo import build_solid_png, run_seed, simulate_bo3_games

TEST_DB_URL = "postgresql://stagecontrol:stagecontrol_dev_pass@localhost:5432/stagecontrol"
TEST_REDIS_URL = "redis://localhost:6379/0"


def test_build_solid_png_has_valid_png_signature_and_ihdr() -> None:
    png = build_solid_png((220, 38, 38), size=16)
    assert png.startswith(b"\x89PNG\r\n\x1a\n")
    assert b"IHDR" in png
    assert b"IEND" in png
    width, height = struct.unpack(">II", png[16:24])
    assert (width, height) == (16, 16)
    assert len(png) < 1024


def test_simulate_bo3_games_produces_valid_winner_and_non_empty_games() -> None:
    rng = random.Random(42)
    p1 = str(uuid.uuid4())
    p2 = str(uuid.uuid4())
    p1_chars = (str(uuid.uuid4()), str(uuid.uuid4()))
    p2_chars = (str(uuid.uuid4()), str(uuid.uuid4()))

    games = simulate_bo3_games(p1, p2, p1_chars, p2_chars, p2, rng)
    assert len(games) in (2, 3)
    p1_wins = sum(1 for g in games if g["winnerUserId"] == p1)
    p2_wins = sum(1 for g in games if g["winnerUserId"] == p2)
    assert p2_wins == 2
    assert p1_wins in (0, 1)
    for g in games:
        assert g["p1CharacterId"] in p1_chars
        assert g["p2CharacterId"] in p2_chars


def test_seed_demo_is_idempotent_when_org_already_exists() -> None:
    suffix = uuid.uuid4().hex[:8]
    owner_id = str(uuid.uuid4())
    org_id = str(uuid.uuid4())
    org_slug = f"seed-idemp-{suffix}"

    with psycopg.connect(TEST_DB_URL) as conn:
        with conn.cursor() as cur:
            cur.execute(
                """
                INSERT INTO users (id, email, password_hash, gamer_tag, platform_role)
                VALUES (%s, %s, 'hash', %s, 'USER')
                """,
                (owner_id, f"seed-idemp-{suffix}@stagecontrol.local", f"SeedIdemp_{suffix}"),
            )
            cur.execute(
                """
                INSERT INTO organizations (id, slug, name, owner_user_id)
                VALUES (%s, %s, %s, %s)
                """,
                (org_id, org_slug, f"Seed Idemp {suffix}", owner_id),
            )
        conn.commit()

    try:
        settings = Settings(database_url=TEST_DB_URL, redis_url=TEST_REDIS_URL, start_worker=False)
        res = run_seed(backend_url="http://127.0.0.1:19999", settings=settings, org_slug=org_slug)
        assert res["skipped"] is True
        assert res["organization_id"] == org_id
        assert res["tournaments"] == []
    finally:
        with psycopg.connect(TEST_DB_URL) as conn:
            with conn.cursor() as cur:
                cur.execute("DELETE FROM organizations WHERE id = %s", (org_id,))
                cur.execute("DELETE FROM users WHERE id = %s", (owner_id,))
            conn.commit()
