"""FastAPI entrypoint and worker lifecycle management."""

import threading
from contextlib import asynccontextmanager
from typing import Any
from uuid import UUID

from fastapi import FastAPI, HTTPException, Query, Request
from psycopg_pool import ConnectionPool
from redis import Redis

from app.config import Settings
from app.db import get_leaderboard
from app.worker import MatchEventsConsumer


def create_app(settings: Settings | None = None) -> FastAPI:
    cfg = settings or Settings.from_env()

    @asynccontextmanager
    async def lifespan(fastapi_app: FastAPI):
        pool = ConnectionPool(conninfo=cfg.database_url, min_size=1, max_size=5, open=True)
        redis_client = Redis.from_url(cfg.redis_url, decode_responses=True)
        stop_event = threading.Event()
        worker_thread: threading.Thread | None = None

        fastapi_app.state.pool = pool
        fastapi_app.state.redis = redis_client

        if cfg.start_worker:
            consumer = MatchEventsConsumer(
                redis_client=redis_client,
                pool=pool,
                stream=cfg.match_events_stream,
                dlq=cfg.match_events_dlq,
                group=cfg.consumer_group,
                consumer=cfg.consumer_name,
                block_ms=cfg.block_ms,
                batch_size=cfg.batch_size,
                claim_min_idle_ms=cfg.claim_min_idle_ms,
                max_retries=cfg.max_retries,
            )
            worker_thread = threading.Thread(
                target=consumer.run_forever,
                args=(stop_event,),
                daemon=True,
                name="match-events-consumer",
            )
            worker_thread.start()

        try:
            yield
        finally:
            stop_event.set()
            if worker_thread is not None:
                worker_thread.join(timeout=2.0)
            redis_client.close()
            pool.close()

    fastapi_app = FastAPI(title="StageControl Analytics Worker", version="0.1.0", lifespan=lifespan)

    @fastapi_app.get("/health")
    def health(request: Request) -> dict[str, str]:
        try:
            with request.app.state.pool.connection() as conn:
                conn.execute("SELECT 1")
            if not request.app.state.redis.ping():
                raise RuntimeError("Redis ping failed")
        except Exception as exc:
            raise HTTPException(status_code=503, detail=str(exc)) from exc
        return {"status": "ok"}

    @fastapi_app.get("/api/v1/leaderboards/{game_id}")
    def leaderboard(
        game_id: UUID,
        request: Request,
        limit: int = Query(default=50, ge=1, le=100),
    ) -> dict[str, Any]:
        entries = get_leaderboard(request.app.state.pool, game_id, limit)
        return {"game_id": str(game_id), "entries": entries}

    return fastapi_app


app = create_app()
