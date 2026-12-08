"""Redis Streams consumer for MATCH_COMPLETED events."""

import json
import logging
import threading
from typing import Any

from psycopg_pool import ConnectionPool
from redis import Redis
from redis.exceptions import ResponseError

from app.db import DEFAULT_UPSET_MIN_ELO_GAP, DEFAULT_UPSET_MIN_SEED_GAP, process_match_completed

logger = logging.getLogger(__name__)


class MatchEventsConsumer:
    """Consumes match events via Redis Consumer Groups with XAUTOCLAIM and DLQ fallback."""

    def __init__(
        self,
        redis_client: Redis,
        pool: ConnectionPool,
        stream: str,
        dlq: str,
        group: str,
        consumer: str,
        block_ms: int = 5000,
        batch_size: int = 20,
        claim_min_idle_ms: int = 30000,
        max_retries: int = 3,
        upset_min_elo_gap: int = DEFAULT_UPSET_MIN_ELO_GAP,
        upset_min_seed_gap: int = DEFAULT_UPSET_MIN_SEED_GAP,
    ) -> None:
        self.redis = redis_client
        self.pool = pool
        self.stream = stream
        self.dlq = dlq
        self.group = group
        self.consumer = consumer
        self.block_ms = block_ms
        self.batch_size = batch_size
        self.claim_min_idle_ms = claim_min_idle_ms
        self.max_retries = max_retries
        self.upset_min_elo_gap = upset_min_elo_gap
        self.upset_min_seed_gap = upset_min_seed_gap

    def ensure_consumer_group(self) -> None:
        try:
            self.redis.xgroup_create(self.stream, self.group, id="0", mkstream=True)
        except ResponseError as exc:
            if "BUSYGROUP" not in str(exc):
                raise

    def process_entry(self, entry_id: str, fields: dict[str, Any]) -> None:
        try:
            raw_payload = fields.get("payload")
            if not raw_payload:
                raise ValueError("Missing 'payload' field in stream entry")
            event = json.loads(raw_payload)
            with self.pool.connection() as conn:
                summary = process_match_completed(
                    conn,
                    event,
                    self.stream,
                    upset_min_elo_gap=self.upset_min_elo_gap,
                    upset_min_seed_gap=self.upset_min_seed_gap,
                )
            if summary is not None:
                self._sync_caches(summary)
            self.redis.xack(self.stream, self.group, entry_id)
        except Exception as exc:
            logger.warning("Failed to process entry %s: %s", entry_id, exc)
            self._handle_failure(entry_id, fields, str(exc))

    def _sync_caches(self, summary: dict[str, Any]) -> None:
        game_id = summary["game_id"]
        self.redis.zadd(
            f"sc:cache:leaderboard:{game_id}:top",
            {
                summary["p1_id"]: summary["new_p1"],
                summary["p2_id"]: summary["new_p2"],
            },
        )
        if summary["has_matchup_updates"]:
            self.redis.delete(f"sc:cache:matchups:{game_id}")

    def _handle_failure(self, entry_id: str, fields: dict[str, Any], error_msg: str) -> None:
        pending = self.redis.xpending_range(
            self.stream, self.group, min=entry_id, max=entry_id, count=1
        )
        deliveries = pending[0]["times_delivered"] if pending else 1
        if deliveries >= self.max_retries:
            self.redis.xadd(
                self.dlq,
                {
                    "original_id": entry_id,
                    "error": error_msg,
                    "payload": str(fields.get("payload", "")),
                },
            )
            self.redis.xack(self.stream, self.group, entry_id)

    def consume_once(self) -> int:
        processed = 0
        _, reclaimed, _ = self.redis.xautoclaim(
            self.stream,
            self.group,
            self.consumer,
            min_idle_time=self.claim_min_idle_ms,
            start_id="0-0",
            count=self.batch_size,
        )
        for entry_id, fields in reclaimed:
            self.process_entry(entry_id, fields)
            processed += 1

        response = self.redis.xreadgroup(
            self.group,
            self.consumer,
            {self.stream: ">"},
            count=self.batch_size,
            block=self.block_ms,
        )
        if response:
            for _, entries in response:
                for entry_id, fields in entries:
                    self.process_entry(entry_id, fields)
                    processed += 1
        return processed

    def run_forever(self, stop_event: threading.Event) -> None:
        self.ensure_consumer_group()
        while not stop_event.is_set():
            try:
                self.consume_once()
            except Exception as exc:
                if stop_event.is_set():
                    break
                logger.exception("Consumer loop error: %s", exc)
                stop_event.wait(1.0)
