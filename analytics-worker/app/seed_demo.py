"""Reproducible, idempotent HTTP seed for a realistic StageControl demo organization."""

from __future__ import annotations

import os
import random
import struct
import zlib
from dataclasses import dataclass
from typing import Any

import httpx
import psycopg
from psycopg_pool import ConnectionPool
from redis import Redis

from app.config import Settings
from app.worker import MatchEventsConsumer

DEMO_ORG_SLUG = "stagecontrol-demo"
DEMO_ORG_NAME = "StageControl Iberia"
DEMO_PASSWORD = "StageControlDemo123!"
RNG_SEED = 20260420

DEMO_PLAYERS: list[dict[str, Any]] = [
    {"tag": "SC_Admin", "country": "ES", "team": "SC", "bio": "TO & Shoto specialist in Madrid.", "color": (220, 38, 38)},
    {"tag": "IberiaStaff", "country": "ES", "team": "SC", "bio": "Bracket runner & rushdown player.", "color": (234, 88, 12)},
    {"tag": "SolBad_ES", "country": "ES", "team": "MAD", "bio": "Aggressive footsies and corner carry.", "color": (217, 119, 6)},
    {"tag": "KuroiKaze", "country": "JP", "team": "DFM", "bio": "Frame trap lab monster.", "color": (22, 163, 74)},
    {"tag": "VegaPrime", "country": "FR", "team": "KARM", "bio": "Patient neutral and whiff punishes.", "color": (13, 148, 136)},
    {"tag": "CrimsonPad", "country": "US", "team": "FLY", "bio": "Hit-confirm consistency over flash.", "color": (2, 132, 199)},
    {"tag": "NekoParry", "country": "JP", "team": "CR", "bio": "Drive Parry reads and setplay.", "color": (37, 99, 235)},
    {"tag": "BisonLegacy", "country": "GB", "team": "END", "bio": "Charge character veteran since SF4.", "color": (79, 70, 229)},
    {"tag": "TigreAzul", "country": "MX", "team": "AZT", "bio": "Grappler mindgames and conditioning.", "color": (124, 58, 237)},
    {"tag": "LunaShoryu", "country": "ES", "team": "BCN", "bio": "Anti-air reactions on point.", "color": (162, 28, 175)},
    {"tag": "HadesMix", "country": "KR", "team": "T1", "bio": "High/low mixups and counterpicks.", "color": (219, 39, 119)},
    {"tag": "ZeroBlock", "country": "BR", "team": "FUR", "bio": "Burnout pressure specialist.", "color": (225, 29, 72)},
    {"tag": "RheinFGC", "country": "DE", "team": "BER", "bio": "Defensive zoning and meter control.", "color": (5, 150, 105)},
    {"tag": "RomaCombo", "country": "IT", "team": "ROM", "bio": "Optimal cash-out combo routes.", "color": (14, 116, 144)},
    {"tag": "ValenRush", "country": "ES", "team": "VLC", "bio": "Local weekly regular climbing ranks.", "color": (101, 163, 13)},
    {"tag": "AkumaSpark", "country": "US", "team": "TSM", "bio": "Glass-cannon offense and vortex.", "color": (180, 83, 9)},
]


@dataclass(frozen=True)
class SeededPlayer:
    user_id: str
    email: str
    gamer_tag: str
    token: str
    main_char_id: str
    pocket_char_id: str


def _png_chunk(tag: bytes, data: bytes) -> bytes:
    crc = zlib.crc32(tag + data) & 0xFFFFFFFF
    return struct.pack(">I", len(data)) + tag + data + struct.pack(">I", crc)


def build_solid_png(rgb: tuple[int, int, int], size: int = 16) -> bytes:
    """Build a minimal valid RGB PNG in pure stdlib without extra image dependencies."""
    signature = b"\x89PNG\r\n\x1a\n"
    ihdr = _png_chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 2, 0, 0, 0))
    row = b"\x00" + bytes(rgb) * size
    idat = _png_chunk(b"IDAT", zlib.compress(row * size))
    iend = _png_chunk(b"IEND", b"")
    return signature + ihdr + idat + iend


def simulate_bo3_games(
    p1_id: str,
    p2_id: str,
    p1_chars: tuple[str, str],
    p2_chars: tuple[str, str],
    winner_id: str,
    rng: random.Random,
) -> list[dict[str, str]]:
    """Simulate 2 or 3 realistic Best-of-3 games with optional loser counterpick."""
    loser_id = p2_id if winner_id == p1_id else p1_id
    if rng.random() < 0.45:
        game_winners = (
            [loser_id, winner_id, winner_id]
            if rng.random() < 0.5
            else [winner_id, loser_id, winner_id]
        )
    else:
        game_winners = [winner_id, winner_id]

    p1_char = p1_chars[0]
    p2_char = p2_chars[0]
    games: list[dict[str, str]] = []
    for idx, gw in enumerate(game_winners):
        if idx > 0:
            prev_winner = game_winners[idx - 1]
            if prev_winner == p2_id and rng.random() < 0.6:
                p1_char = p1_chars[1]
            elif prev_winner == p1_id and rng.random() < 0.6:
                p2_char = p2_chars[1]
        games.append(
            {
                "p1CharacterId": p1_char,
                "p2CharacterId": p2_char,
                "winnerUserId": gw,
            }
        )
    return games


def find_demo_org_state(database_url: str, org_slug: str = DEMO_ORG_SLUG) -> dict[str, Any] | None:
    """Return existing demo organization and tournament IDs if already seeded."""
    with psycopg.connect(database_url) as conn:
        with conn.cursor() as cur:
            cur.execute("SELECT id::text FROM organizations WHERE slug = %s", (org_slug,))
            row = cur.fetchone()
            if row is None:
                return None
            org_id = row[0]
            cur.execute(
                """
                SELECT id::text, name, status
                FROM tournaments
                WHERE organization_id = %s
                ORDER BY created_at ASC
                """,
                (org_id,),
            )
            tournaments = [{"id": r[0], "name": r[1], "status": r[2]} for r in cur.fetchall()]
    return {"organization_id": org_id, "tournaments": tournaments}


def _request_json(
    client: httpx.Client,
    method: str,
    path: str,
    token: str | None = None,
    **kwargs: Any,
) -> Any:
    headers = dict(kwargs.pop("headers", {}))
    if token:
        headers["Authorization"] = f"Bearer {token}"
    response = client.request(method, path, headers=headers, **kwargs)
    if response.status_code >= 400:
        raise RuntimeError(f"{method} {path} failed ({response.status_code}): {response.text}")
    return response.json()


def _create_and_start_tournament(
    client: httpx.Client,
    admin_token: str,
    org_id: str,
    game_id: str,
    name: str,
    bracket_format: str,
    stream_url: str | None,
    players: list[SeededPlayer],
    check_in_count: int | None = None,
    start: bool = True,
) -> tuple[str, list[dict[str, Any]]]:
    payload: dict[str, Any] = {
        "gameId": game_id,
        "name": name,
        "bracketFormat": bracket_format,
        "bestOf": 3,
    }
    if stream_url:
        payload["streamEmbedUrl"] = stream_url

    tournament = _request_json(
        client, "POST", f"/api/v1/organizations/{org_id}/tournaments", token=admin_token, json=payload
    )
    t_id = tournament["id"]
    _request_json(
        client,
        "POST",
        f"/api/v1/organizations/{org_id}/tournaments/{t_id}/open-registration",
        token=admin_token,
    )

    limit_check_in = len(players) if check_in_count is None else check_in_count
    for seed_num, player in enumerate(players, start=1):
        _request_json(
            client,
            "POST",
            f"/api/v1/organizations/{org_id}/tournaments/{t_id}/participants",
            token=player.token,
        )
        if seed_num <= limit_check_in:
            _request_json(
                client,
                "PATCH",
                f"/api/v1/organizations/{org_id}/tournaments/{t_id}/participants/{player.user_id}/check-in",
                token=admin_token,
                json={"seedNumber": seed_num},
            )

    if not start:
        return t_id, []
    sets = _request_json(
        client,
        "POST",
        f"/api/v1/organizations/{org_id}/tournaments/{t_id}/start",
        token=admin_token,
    )
    return t_id, sets


def _drain_match_stream(settings: Settings) -> int:
    pool = ConnectionPool(conninfo=settings.database_url, min_size=1, max_size=3, open=True)
    redis_client = Redis.from_url(settings.redis_url, decode_responses=True)
    total_processed = 0
    try:
        consumer = MatchEventsConsumer(
            redis_client=redis_client,
            pool=pool,
            stream=settings.match_events_stream,
            dlq=settings.match_events_dlq,
            group=settings.consumer_group,
            consumer="seed-demo-drain",
            block_ms=200,
            batch_size=50,
            claim_min_idle_ms=0,
            max_retries=settings.max_retries,
            upset_min_elo_gap=settings.upset_min_elo_gap,
            upset_min_seed_gap=settings.upset_min_seed_gap,
        )
        consumer.ensure_consumer_group()
        while True:
            batch = consumer.consume_once()
            if batch == 0:
                break
            total_processed += batch
    finally:
        redis_client.close()
        pool.close()
    return total_processed


def run_seed(
    backend_url: str | None = None,
    settings: Settings | None = None,
    org_slug: str = DEMO_ORG_SLUG,
) -> dict[str, Any]:
    """Run the idempotent StageControl demo seed and drain analytics events."""
    cfg = settings or Settings.from_env()
    existing = find_demo_org_state(cfg.database_url, org_slug=org_slug)
    if existing is not None:
        return {"skipped": True, **existing}

    base_url = (backend_url or os.getenv("BACKEND_CORE_URL", "http://localhost:8080")).rstrip("/")
    rng = random.Random(RNG_SEED)
    reported_sets = 0

    with httpx.Client(base_url=base_url, timeout=15.0) as client:
        games = {g["slug"]: g["id"] for g in _request_json(client, "GET", "/api/v1/games")}
        sf6_id = games["sf6"]
        sf4_id = games["sf4"]
        sf6_chars = _request_json(client, "GET", f"/api/v1/games/{sf6_id}/characters")
        sf4_chars = _request_json(client, "GET", f"/api/v1/games/{sf4_id}/characters")

        players: list[SeededPlayer] = []
        for idx, spec in enumerate(DEMO_PLAYERS):
            email = f"demo-p{idx + 1:02d}@stagecontrol.gg"
            reg = _request_json(
                client,
                "POST",
                "/api/v1/auth/register",
                json={"email": email, "password": DEMO_PASSWORD, "gamerTag": spec["tag"]},
            )
            user_id = reg["user"]["id"]
            token = reg["accessToken"]

            _request_json(
                client,
                "PUT",
                "/api/v1/players/me/profile",
                token=token,
                json={"countryCode": spec["country"], "teamTag": spec["team"], "bio": spec["bio"]},
            )

            main_char = sf6_chars[idx % len(sf6_chars)]["id"]
            pocket_char = sf6_chars[(idx + 3) % len(sf6_chars)]["id"]
            _request_json(
                client,
                "PUT",
                "/api/v1/players/me/characters",
                token=token,
                json={
                    "gameId": sf6_id,
                    "characters": [
                        {"characterId": main_char, "affinity": "MAIN"},
                        {"characterId": pocket_char, "affinity": "POCKET"},
                    ],
                },
            )
            if idx < 6:
                _request_json(
                    client,
                    "PUT",
                    "/api/v1/players/me/characters",
                    token=token,
                    json={
                        "gameId": sf4_id,
                        "characters": [{"characterId": sf4_chars[idx % len(sf4_chars)]["id"], "affinity": "MAIN"}],
                    },
                )

            png_bytes = build_solid_png(spec["color"])
            _request_json(
                client,
                "POST",
                "/api/v1/players/me/avatar",
                token=token,
                files={"file": (f"{spec['tag'].lower()}.png", png_bytes, "image/png")},
            )

            players.append(
                SeededPlayer(
                    user_id=user_id,
                    email=email,
                    gamer_tag=spec["tag"],
                    token=token,
                    main_char_id=main_char,
                    pocket_char_id=pocket_char,
                )
            )

        admin = players[0]
        staff = players[1]
        org = _request_json(
            client,
            "POST",
            "/api/v1/organizations",
            token=admin.token,
            json={"slug": org_slug, "name": DEMO_ORG_NAME},
        )
        org_id = org["id"]
        _request_json(
            client,
            "POST",
            f"/api/v1/organizations/{org_id}/members",
            token=admin.token,
            json={"userId": staff.user_id, "role": "STAFF"},
        )

        chars_by_user = {p.user_id: (p.main_char_id, p.pocket_char_id) for p in players}
        seed_by_user = {p.user_id: idx + 1 for idx, p in enumerate(players)}

        # Tournament 1: Completed 16-player Double Elimination with upsets & Grand Finals Reset
        t1_id, _ = _create_and_start_tournament(
            client,
            admin.token,
            org_id,
            sf6_id,
            "StageControl Iberia Major — SF6",
            "DOUBLE_ELIMINATION",
            "https://www.twitch.tv/stagecontrol_es",
            players,
        )
        upsets_forced = 0
        while True:
            sets = _request_json(client, "GET", f"/api/v1/organizations/{org_id}/tournaments/{t1_id}/sets")
            ready_sets = [s for s in sets if s["status"] == "READY"]
            if not ready_sets:
                break
            for mset in ready_sets:
                p1_id = mset["player1UserId"]
                p2_id = mset["player2UserId"]
                s1 = seed_by_user[p1_id]
                s2 = seed_by_user[p2_id]

                if mset["bracketSide"] == "GRAND_FINALS" and mset["roundNumber"] == 1:
                    winner_id = p2_id  # Force Grand Finals Reset
                elif mset["bracketSide"] == "GRAND_FINALS":
                    winner_id = p2_id
                elif upsets_forced < 3 and mset["roundNumber"] <= 2 and abs(s1 - s2) >= 2:
                    winner_id = p1_id if s1 > s2 else p2_id
                    upsets_forced += 1
                else:
                    favored = p1_id if s1 < s2 else p2_id
                    underdog = p2_id if favored == p1_id else p1_id
                    winner_id = favored if rng.random() < 0.68 else underdog

                games_payload = simulate_bo3_games(
                    p1_id, p2_id, chars_by_user[p1_id], chars_by_user[p2_id], winner_id, rng
                )
                _request_json(
                    client,
                    "POST",
                    f"/api/v1/organizations/{org_id}/tournaments/{t1_id}/sets/{mset['id']}/result",
                    token=staff.token,
                    json={"games": games_payload},
                )
                reported_sets += 1

        # Tournament 2: In-progress 8-player Double Elimination (complete Winners R1 only)
        t2_id, t2_sets = _create_and_start_tournament(
            client,
            admin.token,
            org_id,
            sf6_id,
            "Madrid Weekly #42 — Live Bracket",
            "DOUBLE_ELIMINATION",
            "https://www.twitch.tv/stagecontrol_es",
            players[:8],
        )
        for mset in t2_sets:
            if mset["bracketSide"] == "WINNERS" and mset["roundNumber"] == 1 and mset["status"] == "READY":
                p1_id = mset["player1UserId"]
                p2_id = mset["player2UserId"]
                winner_id = p1_id if seed_by_user[p1_id] < seed_by_user[p2_id] else p2_id
                games_payload = simulate_bo3_games(
                    p1_id, p2_id, chars_by_user[p1_id], chars_by_user[p2_id], winner_id, rng
                )
                _request_json(
                    client,
                    "POST",
                    f"/api/v1/organizations/{org_id}/tournaments/{t2_id}/sets/{mset['id']}/result",
                    token=staff.token,
                    json={"games": games_payload},
                )
                reported_sets += 1

        # Tournament 3: Registration open SF4 tournament
        t3_id, _ = _create_and_start_tournament(
            client,
            admin.token,
            org_id,
            sf4_id,
            "Retro Throwback — SF4 Open",
            "SINGLE_ELIMINATION",
            None,
            players[:6],
            check_in_count=4,
            start=False,
        )

    events_processed = _drain_match_stream(cfg)
    return {
        "skipped": False,
        "organization_id": org_id,
        "organization_slug": org_slug,
        "tournaments": [
            {"id": t1_id, "status": "COMPLETED", "name": "StageControl Iberia Major — SF6"},
            {"id": t2_id, "status": "IN_PROGRESS", "name": "Madrid Weekly #42 — Live Bracket"},
            {"id": t3_id, "status": "REGISTRATION", "name": "Retro Throwback — SF4 Open"},
        ],
        "players_created": len(players),
        "reported_sets": reported_sets,
        "events_processed": events_processed,
        "demo_admin": {"email": admin.email, "password": DEMO_PASSWORD},
        "demo_staff": {"email": staff.email, "password": DEMO_PASSWORD},
    }


def main() -> None:
    summary = run_seed()
    if summary["skipped"]:
        print(f"[seed_demo] Demo org '{DEMO_ORG_SLUG}' already exists ({summary['organization_id']}). Skipping.")
        for t in summary["tournaments"]:
            print(f"  - {t['status']}: {t['name']} ({t['id']})")
        return

    print(f"[seed_demo] Seeded '{summary['organization_slug']}' ({summary['organization_id']})")
    print(f"  Players: {summary['players_created']} | Sets reported: {summary['reported_sets']} | Stream events processed: {summary['events_processed']}")
    print(f"  Admin login: {summary['demo_admin']['email']} / {summary['demo_admin']['password']}")
    print(f"  Staff login: {summary['demo_staff']['email']} / {summary['demo_staff']['password']}")
    for t in summary["tournaments"]:
        print(f"  - {t['status']}: {t['name']} ({t['id']})")


if __name__ == "__main__":
    main()
