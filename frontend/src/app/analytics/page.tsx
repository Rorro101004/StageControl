"use client";

import React, { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { BarChart3, Flame, Trophy } from "lucide-react";
import { api } from "@/lib/api";
import { buildPlayersMap, displayGameName, initialsFor } from "@/lib/fgc";
import type { Game, LeaderboardEntry, MatchupsResponse, PlayerProfile } from "@/lib/types";
import { MatchupHeatmap } from "@/components/matchup-heatmap";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

export default function AnalyticsPage() {
  const [games, setGames] = useState<Game[]>([]);
  const [selectedGameId, setSelectedGameId] = useState<string>("");
  const [matchups, setMatchups] = useState<MatchupsResponse | null>(null);
  const [leaderboard, setLeaderboard] = useState<LeaderboardEntry[]>([]);
  const [playersById, setPlayersById] = useState<Record<string, PlayerProfile>>({});
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    Promise.all([api.listGames(), api.listPlayers()])
      .then(([gamesRes, playersRes]) => {
        if (!active) return;
        setGames(gamesRes);
        setPlayersById(buildPlayersMap(playersRes));
        const sf6 = gamesRes.find((g) => g.slug === "sf6") ?? gamesRes[0];
        if (sf6) setSelectedGameId(sf6.id);
        else setLoading(false);
      })
      .catch((err) => {
        if (active) {
          setError(err instanceof Error ? err.message : "Error cargando analítica");
          setLoading(false);
        }
      });
    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    if (!selectedGameId) return;
    let active = true;
    setLoading(true);
    Promise.all([api.getMatchups(selectedGameId), api.getLeaderboard(selectedGameId, 50)])
      .then(([mu, lb]) => {
        if (!active) return;
        setMatchups(mu);
        setLeaderboard(lb);
        setError(null);
      })
      .catch((err) => {
        if (active) setError(err instanceof Error ? err.message : "Error consultando analytics-worker");
      })
      .finally(() => {
        if (active) setLoading(false);
      });
    return () => {
      active = false;
    };
  }, [selectedGameId]);

  const selectedGame = games.find((g) => g.id === selectedGameId) ?? null;

  const kpis = useMemo(() => {
    const totalGameRows = (matchups?.matchups ?? []).reduce((acc, m) => acc + m.total_games, 0);
    const totalGamesAnalyzed = Math.round(totalGameRows / 2);

    const usageByChar: Record<string, { name: string; count: number }> = {};
    for (const m of matchups?.matchups ?? []) {
      const entry = (usageByChar[m.character_id] ??= { name: m.character_name, count: 0 });
      entry.count += m.total_games;
    }
    const mostPlayed = Object.values(usageByChar).sort((a, b) => b.count - a.count)[0] ?? null;
    const topPlayer = leaderboard[0] ?? null;
    return {
      totalGamesAnalyzed,
      mostPlayed,
      topPlayer,
    };
  }, [matchups, leaderboard]);

  return (
    <div className="mx-auto max-w-[1440px] px-4 py-6 space-y-6">
      {/* HEADER + GAME SWITCHER + KPI STRIP */}
      <div className="flex flex-col justify-between gap-4 border-2 border-[#141413] bg-white p-5 shadow-hard lg:flex-row lg:items-center">
        <div className="space-y-3">
          <h1 className="font-display text-3xl font-extrabold uppercase italic tracking-tight text-[#141413]">
            ANALÍTICA COMPETITIVA · {selectedGame ? displayGameName(selectedGame).toUpperCase() : "FGC"}
          </h1>

          <div className="flex flex-wrap gap-2" role="tablist" aria-label="Selector de juego">
            {games.map((g) => (
              <button
                key={g.id}
                type="button"
                onClick={() => setSelectedGameId(g.id)}
                className={cn(
                  "btn-tactile border-2 border-[#141413] px-3.5 py-1.5 font-display text-sm font-extrabold uppercase tracking-wider cursor-pointer",
                  selectedGameId === g.id
                    ? "bg-[#D9381E] text-white"
                    : "bg-[#FAF9F5] text-[#141413] hover:bg-white"
                )}
              >
                {displayGameName(g).toUpperCase()}
              </button>
            ))}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-4 border-2 border-[#141413] bg-[#FAF9F5] px-4 py-3 font-mono-tabular text-xs">
          <div className="flex items-center gap-2">
            <BarChart3 className="h-4 w-4 text-[#D9381E]" />
            <span>
              <strong className="text-sm text-[#141413]">{kpis.totalGamesAnalyzed}</strong>{" "}
              <span className="text-[#5C5A52]">GAMES ANALIZADOS</span>
            </span>
          </div>
          <span className="hidden text-[#DCD9D0] sm:inline">|</span>
          <div className="flex items-center gap-2">
            <Flame className="h-4 w-4 text-[#F59E0B]" />
            <span>
              <span className="text-[#5C5A52]">MÁS JUGADO:</span>{" "}
              <strong className="text-[#141413]">
                {kpis.mostPlayed ? `${kpis.mostPlayed.name.toUpperCase()} (${kpis.mostPlayed.count})` : "—"}
              </strong>
            </span>
          </div>
          <span className="hidden text-[#DCD9D0] sm:inline">|</span>
          <div className="flex items-center gap-2">
            <Trophy className="h-4 w-4 text-[#1D4ED8]" />
            <span>
              <span className="text-[#5C5A52]">MÁXIMO ELO:</span>{" "}
              <strong className="text-[#141413]">
                {kpis.topPlayer ? `${kpis.topPlayer.elo_rating} (${kpis.topPlayer.gamer_tag})` : "—"}
              </strong>
            </span>
          </div>
        </div>
      </div>

      {error && (
        <div className="border-2 border-[#141413] bg-[#FEF2F2] p-4 font-mono-tabular text-xs text-[#991B1B]">
          {error}
        </div>
      )}

      {/* HEATMAP */}
      <section className="hud-chamfer border-2 border-[#141413] bg-white p-5 shadow-hard space-y-4">
        <div className="flex flex-wrap items-baseline justify-between gap-2 border-b-2 border-[#141413] pb-2">
          <h2 className="font-display text-2xl font-extrabold uppercase tracking-tight text-[#141413]">
            HEATMAP DE MATCHUPS{" "}
            <span className="font-mono-tabular text-xs font-normal text-[#5C5A52]">
              (WINRATE personaje vs personaje)
            </span>
          </h2>
        </div>

        {loading && !matchups ? (
          <div className="py-12 text-center font-mono-tabular text-xs text-[#5C5A52]">
            Cargando matriz de matchups...
          </div>
        ) : matchups ? (
          <MatchupHeatmap characters={matchups.characters} matchups={matchups.matchups} />
        ) : null}
      </section>

      {/* LEADERBOARD GLOBAL ELO */}
      <section className="hud-chamfer border-2 border-[#141413] bg-white p-5 shadow-hard space-y-4">
        <div className="flex items-center justify-between border-b-2 border-[#141413] pb-2">
          <h2 className="font-display text-2xl font-extrabold uppercase tracking-tight text-[#141413]">
            LEADERBOARD GLOBAL ELO
          </h2>
          <span className="font-mono-tabular text-xs font-bold text-[#5C5A52]">
            {leaderboard.length} CLASIFICADOS
          </span>
        </div>

        {leaderboard.length === 0 ? (
          <div className="border border-dashed border-[#141413] bg-[#F6F5F1] p-6 text-center font-mono-tabular text-xs text-[#5C5A52]">
            Todavía no hay sets completados para este título.
          </div>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full border-collapse text-left text-sm">
              <thead>
                <tr className="border-b-2 border-[#141413] bg-[#EAE7DF] font-mono-tabular text-[11px] font-bold uppercase text-[#141413]">
                  <th className="px-3 py-2">#</th>
                  <th className="px-3 py-2">Jugador</th>
                  <th className="px-3 py-2">Personajes</th>
                  <th className="px-3 py-2 text-right">Sets W-L</th>
                  <th className="px-3 py-2 text-right">Winrate %</th>
                  <th className="px-3 py-2 text-right">ELO Actual</th>
                  <th className="px-3 py-2 text-right">Pico ELO</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#DCD9D0]">
                {leaderboard.map((entry, idx) => {
                  const prof = playersById[entry.user_id];
                  const gameRoster = (prof?.characters ?? []).filter((c) => c.gameId === selectedGameId);
                  const mainChar = gameRoster.find((c) => c.affinity === "MAIN");
                  const pocketChar = gameRoster.find((c) => c.affinity === "POCKET");
                  const winrate =
                    entry.matches_played > 0
                      ? ((entry.wins / entry.matches_played) * 100).toFixed(1)
                      : "0.0";
                  return (
                    <tr key={entry.user_id} className="hover:bg-[#FAF9F5]">
                      <td className="px-3 py-2.5 font-mono-tabular text-xs font-bold text-[#5C5A52]">
                        #{idx + 1}
                      </td>
                      <td className="px-3 py-2.5">
                        <Link
                          href={`/players/${entry.user_id}`}
                          className="inline-flex items-center gap-2.5 font-display text-base font-extrabold uppercase tracking-tight text-[#141413] hover:text-[#D9381E]"
                        >
                          {prof?.avatarUrl ? (
                            <img
                              src={prof.avatarUrl}
                              alt={entry.gamer_tag}
                              className="h-7 w-7 border border-[#141413] object-cover"
                            />
                          ) : (
                            <span className="inline-flex h-7 w-7 items-center justify-center border border-[#141413] bg-[#EAE7DF] font-mono-tabular text-[10px] font-bold">
                              {initialsFor(entry.gamer_tag)}
                            </span>
                          )}
                          {prof?.teamTag && (
                            <span className="font-mono-tabular text-xs text-[#5C5A52]">
                              [{prof.teamTag}]
                            </span>
                          )}
                          <span>{entry.gamer_tag}</span>
                          {prof?.countryCode && (
                            <span className="border border-[#DCD9D0] bg-[#F6F5F1] px-1 font-mono-tabular text-[10px] text-[#5C5A52]">
                              {prof.countryCode}
                            </span>
                          )}
                        </Link>
                      </td>
                      <td className="px-3 py-2.5">
                        <div className="flex flex-wrap gap-1.5">
                          {mainChar?.characterName && (
                            <Badge variant="default">MAIN: {mainChar.characterName}</Badge>
                          )}
                          {pocketChar?.characterName && (
                            <Badge variant="muted">POCKET: {pocketChar.characterName}</Badge>
                          )}
                          {!mainChar && !pocketChar && (
                            <span className="font-mono-tabular text-xs text-[#5C5A52]">—</span>
                          )}
                        </div>
                      </td>
                      <td className="px-3 py-2.5 text-right font-mono-tabular text-xs font-semibold">
                        {entry.wins} - {entry.losses}
                      </td>
                      <td className="px-3 py-2.5 text-right font-mono-tabular text-xs font-bold">
                        {winrate}%
                      </td>
                      <td className="px-3 py-2.5 text-right font-mono-tabular text-sm font-extrabold text-[#141413]">
                        {entry.elo_rating}
                      </td>
                      <td className="px-3 py-2.5 text-right font-mono-tabular text-xs text-[#5C5A52]">
                        {entry.peak_elo}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </section>
    </div>
  );
}
