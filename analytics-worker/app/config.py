import os
import socket
from dataclasses import dataclass


def _parse_origins(raw: str) -> tuple[str, ...]:
    origins = tuple(item.strip() for item in raw.split(",") if item.strip())
    return origins or ("http://localhost:3000",)


@dataclass(frozen=True)
class Settings:
    """Environment configuration for the StageControl analytics worker."""

    database_url: str
    redis_url: str
    match_events_stream: str = "sc:stream:match-events"
    match_events_dlq: str = "sc:stream:match-events:dlq"
    consumer_group: str = "cg-analytics-worker"
    consumer_name: str = f"worker-{socket.gethostname()}"
    block_ms: int = 5000
    batch_size: int = 20
    claim_min_idle_ms: int = 30000
    max_retries: int = 3
    start_worker: bool = True
    cors_origins: tuple[str, ...] = ("http://localhost:3000",)
    matchups_cache_ttl_seconds: int = 300
    upset_min_elo_gap: int = 100
    upset_min_seed_gap: int = 2

    @classmethod
    def from_env(cls) -> "Settings":
        return cls(
            database_url=os.getenv(
                "DATABASE_URL",
                "postgresql://stagecontrol:stagecontrol_dev_pass@localhost:5432/stagecontrol",
            ),
            redis_url=os.getenv("REDIS_URL", "redis://localhost:6379/0"),
            match_events_stream=os.getenv("MATCH_EVENTS_STREAM", "sc:stream:match-events"),
            match_events_dlq=os.getenv("MATCH_EVENTS_DLQ", "sc:stream:match-events:dlq"),
            consumer_group=os.getenv("CONSUMER_GROUP", "cg-analytics-worker"),
            consumer_name=os.getenv("CONSUMER_NAME", f"worker-{socket.gethostname()}"),
            block_ms=int(os.getenv("REDIS_STREAM_BLOCK_MS", "5000")),
            batch_size=int(os.getenv("STREAM_BATCH_SIZE", "20")),
            claim_min_idle_ms=int(os.getenv("CLAIM_MIN_IDLE_MS", "30000")),
            max_retries=int(os.getenv("MAX_RETRIES", "3")),
            start_worker=os.getenv("START_WORKER", "true").lower() == "true",
            cors_origins=_parse_origins(os.getenv("CORS_ORIGINS", "http://localhost:3000")),
            matchups_cache_ttl_seconds=int(os.getenv("MATCHUPS_CACHE_TTL_SECONDS", "300")),
            upset_min_elo_gap=int(os.getenv("UPSET_MIN_ELO_GAP", "100")),
            upset_min_seed_gap=int(os.getenv("UPSET_MIN_SEED_GAP", "2")),
        )
