"use client";

import React, { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useParams } from "next/navigation";
import { ArrowLeft } from "lucide-react";
import { api } from "@/lib/api";
import { formatShortDate, initialsFor } from "@/lib/fgc";
import type { EloHistoryEntry, Game, LeaderboardEntry, PlayerProfile } from "@/lib/types";
import { Badge } from "@/components/ui/badge";

export default function PlayerDetailPage() {
  const params = useParams<{ id: string }>();
  const userId = params.id;

  const [player, setPlayer] = useState<PlayerProfile | null>(null);
  const [history, setHistory] = useState<EloHistoryEntry[]>([]);
  const [games, setGames] = useState<Game[]>([]);
  const [lbEntry, setLbEntry] = useState<LeaderboardEntry | null>(null);
  const [hoveredIdx, setHoveredIdx] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([
      api.getPlayer(userId),
      api.getPlayerEloHistory(userId, undefined, 50).catch(() => []),
      api.listGames(),
    ])
      .then(async ([prof, hist, gamesRes]) => {
        if (!active) return;
        setPlayer(prof);
        setHistory(hist);
        setGames(gamesRes);
        const sf6 = gamesRes.find((g) => g.slug === "sf6") ?? gamesRes[0];
        if (sf6) {
          const lb = await api.getLeaderboard(sf6.id, 100).catch(() => []);
          if (active) setLbEntry(lb.find((e) => e.user_id === userId) ?? null);
        }
      })
      .catch((err) => {
        if (active) setError(err instanceof Error ? err.message : "No se encontró el jugador");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [userId]);

  const chronological = useMemo(() => [...history].reverse(), [history]);

  const stats = useMemo(() => {
    const currentElo = lbEntry?.elo_rating ?? chronological.at(-1)?.elo_after ?? 1200;
    const peakElo =
      lbEntry?.peak_elo ??
      Math.max(1200, ...chronological.map((h) => h.elo_after));
    const wins = lbEntry?.wins ?? chronological.filter((h) => h.delta > 0).length;
    const losses = lbEntry?.losses ?? chronological.filter((h) => h.delta <= 0).length;
    const total = wins + losses;
    const winrate = total > 0 ? ((wins / total) * 100).toFixed(1) : "0.0";
    return { currentElo, peakElo, wins, losses, winrate };
  }, [lbEntry, chronological]);

  const gamesById = useMemo(() => {
    const map: Record<string, Game> = {};
    for (const g of games) map[g.id] = g;
    return map;
  }, [games]);

  if (loading) {
    return (
      <div className="mx-auto max-w-[1440px] px-4 py-10 font-mono-tabular text-xs text-[#5C5A52]">
        Cargando ficha del jugador...
      </div>
    );
  }

  if (error || !player) {
    return (
      <div className="mx-auto max-w-3xl px-4 py-10 space-y-4">
        <div className="border-2 border-[#141413] bg-[#FEF2F2] p-5 font-mono-tabular text-xs text-[#991B1B]">
          {error ?? "Jugador no encontrado"}
        </div>
        <Link href="/players" className="inline-flex items-center gap-1 font-display text-sm font-bold uppercase">
          <ArrowLeft className="h-4 w-4" /> Volver al directorio
        </Link>
      </div>
    );
  }

  // Build SVG Elo line coordinates
  const svgW = 560;
  const svgH = 210;
  const padX = 36;
  const padY = 22;
  const elos = chronological.map((h) => h.elo_after);
  const minElo = elos.length > 0 ? Math.min(...elos) - 15 : 1150;
  const maxElo = elos.length > 0 ? Math.max(...elos) + 15 : 1250;
  const span = Math.max(20, maxElo - minElo);

  const points = chronological.map((h, i) => {
    const x =
      chronological.length === 1
        ? svgW / 2
        : padX + (i / (chronological.length - 1)) * (svgW - padX * 2);
    const y = padY + (1 - (h.elo_after - minElo) / span) * (svgH - padY * 2);
    return { x, y, entry: h };
  });
  const polylinePoints = points.map((pt) => `${pt.x},${pt.y}`).join(" ");

  return (
    <div className="mx-auto max-w-[1440px] px-4 py-6 space-y-6">
      <Link
        href="/players"
        className="inline-flex items-center gap-1.5 font-display text-sm font-bold uppercase tracking-wider text-[#141413] hover:text-[#D9381E]"
      >
        <ArrowLeft className="h-4 w-4" /> Volver al directorio
      </Link>

      {/* HERO CARD */}
      <section className="hud-chamfer relative overflow-hidden border-2 border-[#141413] bg-white p-6 shadow-hard">
        <span
          aria-hidden="true"
          className="pointer-events-none absolute right-6 top-2 select-none font-display text-7xl font-extrabold uppercase italic tracking-tighter text-[#EAE7DF] sm:text-8xl"
        >
          {player.gamerTag}
        </span>

        <div className="relative z-10 flex flex-col justify-between gap-6 lg:flex-row lg:items-center">
          <div className="flex flex-wrap items-center gap-5">
            {player.avatarUrl ? (
              <img
                src={player.avatarUrl}
                alt={player.gamerTag}
                className="h-20 w-20 border-2 border-[#141413] object-cover shadow-hard-sm"
              />
            ) : (
              <div className="flex h-20 w-20 items-center justify-center border-2 border-[#141413] bg-[#EAE7DF] font-display text-3xl font-extrabold shadow-hard-sm">
                {initialsFor(player.gamerTag)}
              </div>
            )}

            <div className="space-y-2">
              <div className="flex flex-wrap items-center gap-2">
                <h1 className="font-display text-4xl font-extrabold uppercase italic tracking-tight text-[#141413]">
                  {player.gamerTag}
                </h1>
                {player.teamTag && <Badge variant="dark">{player.teamTag}</Badge>}
                {player.countryCode && <Badge variant="default">{player.countryCode}</Badge>}
              </div>
              {player.bio && <p className="max-w-xl text-sm text-[#5C5A52]">{player.bio}</p>}
              <div className="flex flex-wrap gap-1.5">
                {player.characters.map((c) => (
                  <Badge
                    key={`${c.gameId}-${c.characterId}`}
                    variant={c.affinity === "MAIN" ? "live" : "blue"}
                  >
                    {c.affinity}: {c.characterName ?? c.characterSlug} ({gamesById[c.gameId]?.slug.toUpperCase() ?? "FGC"})
                  </Badge>
                ))}
              </div>
            </div>
          </div>

          <div className="grid grid-cols-3 gap-3 shrink-0">
            <div className="border-2 border-[#141413] bg-[#141413] px-4 py-3 text-white">
              <div className="font-mono-tabular text-[10px] uppercase text-[#B8B4A8]">ELO ACTUAL</div>
              <div className="font-mono-tabular text-2xl font-extrabold">{stats.currentElo}</div>
            </div>
            <div className="border-2 border-[#141413] bg-[#FAF9F5] px-4 py-3">
              <div className="font-mono-tabular text-[10px] uppercase text-[#5C5A52]">PICO ELO</div>
              <div className="font-mono-tabular text-2xl font-extrabold text-[#141413]">{stats.peakElo}</div>
            </div>
            <div className="border-2 border-[#141413] bg-[#FAF9F5] px-4 py-3">
              <div className="font-mono-tabular text-[10px] uppercase text-[#5C5A52]">WINRATE</div>
              <div className="font-mono-tabular text-2xl font-extrabold text-[#141413]">
                {stats.winrate}%
              </div>
              <div className="font-mono-tabular text-[10px] text-[#5C5A52]">
                {stats.wins}W - {stats.losses}L
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* CHART + RECENT SETS */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        <section className="lg:col-span-7 border-2 border-[#141413] bg-white p-5 shadow-hard space-y-3">
          <div className="flex items-center justify-between border-b-2 border-[#141413] pb-2">
            <h2 className="font-display text-2xl font-extrabold uppercase">EVOLUCIÓN ELO</h2>
            {hoveredIdx !== null && points[hoveredIdx] && (
              <span className="border border-[#141413] bg-[#FAF9F5] px-2 py-0.5 font-mono-tabular text-xs font-bold">
                {points[hoveredIdx].entry.elo_after} ELO ({points[hoveredIdx].entry.delta >= 0 ? "+" : ""}
                {points[hoveredIdx].entry.delta})
              </span>
            )}
          </div>

          {points.length === 0 ? (
            <div className="border border-dashed border-[#141413] bg-[#F6F5F1] p-8 text-center font-mono-tabular text-xs text-[#5C5A52]">
              Sin partidas registradas en el historial Elo.
            </div>
          ) : (
            <svg viewBox={`0 0 ${svgW} ${svgH}`} className="w-full h-auto bg-[#FAF9F5] border border-[#DCD9D0]">
              {[0.25, 0.5, 0.75].map((ratio) => {
                const y = padY + ratio * (svgH - padY * 2);
                return (
                  <line
                    key={ratio}
                    x1={padX}
                    y1={y}
                    x2={svgW - padX}
                    y2={y}
                    stroke="#DCD9D0"
                    strokeDasharray="4 4"
                  />
                );
              })}
              {points.length > 1 && (
                <polyline
                  fill="none"
                  stroke="#D9381E"
                  strokeWidth="2.5"
                  points={polylinePoints}
                />
              )}
              {points.map((pt, idx) => (
                <circle
                  key={pt.entry.id}
                  cx={pt.x}
                  cy={pt.y}
                  r={hoveredIdx === idx ? 6 : 4}
                  fill={pt.entry.delta >= 0 ? "#059669" : "#D9381E"}
                  stroke="#141413"
                  strokeWidth="1.5"
                  className="cursor-pointer"
                  onMouseEnter={() => setHoveredIdx(idx)}
                  onMouseLeave={() => setHoveredIdx(null)}
                />
              ))}
            </svg>
          )}
        </section>

        <section className="lg:col-span-5 border-2 border-[#141413] bg-white p-5 shadow-hard space-y-3">
          <h2 className="border-b-2 border-[#141413] pb-2 font-display text-2xl font-extrabold uppercase">
            HISTORIAL DE SETS ({history.length})
          </h2>

          {history.length === 0 ? (
            <div className="border border-dashed border-[#141413] bg-[#F6F5F1] p-6 text-center font-mono-tabular text-xs text-[#5C5A52]">
              Sin historial disponible.
            </div>
          ) : (
            <div className="max-h-72 space-y-2 overflow-y-auto pr-1">
              {history.map((h) => {
                const won = h.delta >= 0;
                return (
                  <div
                    key={h.id}
                    className="flex items-center justify-between gap-3 border-2 border-[#141413] bg-[#FAF9F5] px-3 py-2"
                  >
                    <div className="flex items-center gap-2.5">
                      <span
                        className={`inline-flex h-6 w-6 items-center justify-center border border-[#141413] font-mono-tabular text-xs font-extrabold text-white ${
                          won ? "bg-[#059669]" : "bg-[#D9381E]"
                        }`}
                      >
                        {won ? "W" : "L"}
                      </span>
                      <div>
                        <div className="font-mono-tabular text-xs font-bold uppercase text-[#141413]">
                          {h.game_slug.toUpperCase()} · {h.elo_before} → {h.elo_after}
                        </div>
                        <div className="font-mono-tabular text-[10px] text-[#5C5A52]">
                          {formatShortDate(h.recorded_at)}
                        </div>
                      </div>
                    </div>
                    <span
                      className={`font-mono-tabular text-xs font-extrabold ${
                        won ? "text-[#059669]" : "text-[#D9381E]"
                      }`}
                    >
                      {won ? `+${h.delta}` : h.delta}
                    </span>
                  </div>
                );
              })}
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
