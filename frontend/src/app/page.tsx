"use client";

import React, { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { AlertTriangle, ArrowRight, Radio, Star, Trophy, Users } from "lucide-react";
import { api } from "@/lib/api";
import {
  buildPlayersMap,
  displayGameName,
  formatRelativeTime,
  formatShortDate,
  initialsFor,
  shortGameTag,
} from "@/lib/fgc";
import type { Game, Organization, Participant, PlayerProfile, Tournament, UpsetAlert } from "@/lib/types";
import { Badge } from "@/components/ui/badge";
import { cn } from "@/lib/utils";

type StatusFilter = "ALL" | "IN_PROGRESS" | "REGISTRATION" | "COMPLETED";

export default function HomePage() {
  const [org, setOrg] = useState<Organization | null>(null);
  const [games, setGames] = useState<Game[]>([]);
  const [tournaments, setTournaments] = useState<Tournament[]>([]);
  const [participantsByTournament, setParticipantsByTournament] = useState<Record<string, Participant[]>>({});
  const [playersById, setPlayersById] = useState<Record<string, PlayerProfile>>({});
  const [upsets, setUpsets] = useState<UpsetAlert[]>([]);
  const [statusFilter, setStatusFilter] = useState<StatusFilter>("ALL");
  const [gameFilter, setGameFilter] = useState<string>("ALL");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    let active = true;
    async function load() {
      try {
        const [orgs, gamesRes, playersRes] = await Promise.all([
          api.listOrganizations(),
          api.listGames(),
          api.listPlayers(),
        ]);
        if (!active) return;

        setGames(gamesRes);
        setPlayersById(buildPlayersMap(playersRes));

        const picked = orgs.find((o) => o.slug === "stagecontrol-demo") ?? orgs[0];
        if (!picked) {
          setLoading(false);
          return;
        }
        setOrg(picked);

        const [tournamentsRes, upsetsRes] = await Promise.all([
          api.listOrgTournaments(picked.id),
          api.listUpsets({ organizationId: picked.id, limit: 8 }).catch(() => []),
        ]);
        if (!active) return;

        setTournaments(tournamentsRes);
        setUpsets(upsetsRes);

        const participantEntries = await Promise.all(
          tournamentsRes.map(async (t) => {
            try {
              const list = await api.listTournamentParticipants(picked.id, t.id);
              return [t.id, list] as const;
            } catch {
              return [t.id, [] as Participant[]] as const;
            }
          })
        );
        if (!active) return;
        setParticipantsByTournament(Object.fromEntries(participantEntries));
      } catch (err) {
        if (!active) return;
        setError(err instanceof Error ? err.message : "No se pudo conectar con StageControl");
      } finally {
        if (active) setLoading(false);
      }
    }
    load();
    return () => {
      active = false;
    };
  }, []);

  const gamesById = useMemo(() => {
    const map: Record<string, Game> = {};
    for (const g of games) map[g.id] = g;
    return map;
  }, [games]);

  const featuredTournament = useMemo(
    () => tournaments.find((t) => t.status === "IN_PROGRESS") ?? tournaments[0] ?? null,
    [tournaments]
  );

  const counts = useMemo(
    () => ({
      ALL: tournaments.length,
      IN_PROGRESS: tournaments.filter((t) => t.status === "IN_PROGRESS").length,
      REGISTRATION: tournaments.filter((t) => t.status === "REGISTRATION").length,
      COMPLETED: tournaments.filter((t) => t.status === "COMPLETED").length,
    }),
    [tournaments]
  );

  const filteredTournaments = useMemo(
    () =>
      tournaments.filter((t) => {
        if (statusFilter !== "ALL" && t.status !== statusFilter) return false;
        if (gameFilter !== "ALL" && t.gameId !== gameFilter) return false;
        return true;
      }),
    [tournaments, statusFilter, gameFilter]
  );

  const featuredGame = featuredTournament ? gamesById[featuredTournament.gameId] : undefined;
  const featuredParticipants = featuredTournament
    ? participantsByTournament[featuredTournament.id] ?? []
    : [];

  return (
    <div className="mx-auto max-w-[1440px] px-4 py-6 space-y-6">
      {error && (
        <div className="border-2 border-[#141413] bg-[#FEF2F2] p-4 shadow-hard-sm font-mono-tabular text-xs text-[#991B1B]">
          Error cargando datos de backend: {error}
        </div>
      )}

      {/* HERO STRIP */}
      {featuredTournament ? (
        <section aria-label="Torneo destacado" className="relative pt-3">
          <div className="absolute left-3 top-0 z-10 -skew-x-12 border-2 border-[#141413] bg-[#D9381E] px-3 py-1 shadow-hard-sm">
            <span className="inline-flex skew-x-12 items-center gap-1.5 font-display text-xs font-extrabold uppercase tracking-wider text-white">
              <Star className="h-3.5 w-3.5 fill-white" />
              {featuredTournament.status === "IN_PROGRESS" ? "EN VIVO AHORA" : "TORNEO DESTACADO"}
            </span>
          </div>

          <div className="hud-chamfer relative overflow-hidden border-2 border-[#141413] bg-white p-5 pt-7 shadow-hard sm:p-6 sm:pt-8">
            <span
              aria-hidden="true"
              className="pointer-events-none absolute right-6 top-1 select-none font-display text-7xl font-extrabold uppercase italic tracking-tighter text-[#EAE7DF] sm:text-8xl"
            >
              {shortGameTag(featuredGame?.slug)}
            </span>

            <div className="relative z-10 flex flex-col justify-between gap-5 lg:flex-row lg:items-center">
              <div className="space-y-2.5">
                <h1 className="font-display text-3xl font-extrabold uppercase italic tracking-tight text-[#141413] sm:text-4xl">
                  {featuredTournament.name}
                </h1>
                <div className="flex flex-wrap items-center gap-2 font-mono-tabular text-xs text-[#5C5A52]">
                  <Badge variant="default">{featuredGame ? displayGameName(featuredGame) : "FGC"}</Badge>
                  <span>{featuredTournament.bracketFormat.replace("_", " ")}</span>
                  <span>·</span>
                  <span>BO{featuredTournament.bestOf}</span>
                  <span>·</span>
                  <span>{featuredParticipants.length} JUGADORES</span>
                </div>
                <div className="flex flex-wrap items-center gap-4 pt-1 font-mono-tabular text-xs">
                  <span className="inline-flex items-center gap-1.5 text-[#141413]">
                    <Users className="h-3.5 w-3.5 text-[#5C5A52]" />
                    {featuredParticipants.filter((p) => p.checkedIn).length} check-in
                  </span>
                  {featuredTournament.status === "IN_PROGRESS" && (
                    <span className="inline-flex items-center gap-1.5 font-bold text-[#D9381E]">
                      <Radio className="h-3.5 w-3.5" />
                      STREAM &amp; SSE ACTIVO
                    </span>
                  )}
                </div>
              </div>

              <div className="shrink-0">
                <Link
                  href={`/tournaments/${featuredTournament.id}`}
                  className="btn-tactile inline-flex items-center gap-2 border-2 border-[#141413] bg-[#D9381E] px-5 py-3 font-display text-base font-extrabold uppercase tracking-wider text-white hover:bg-[#B82D16]"
                >
                  <span>ENTRAR AL BRACKET EN VIVO</span>
                  <ArrowRight className="h-4 w-4" />
                </Link>
              </div>
            </div>
          </div>
        </section>
      ) : loading ? (
        <div className="h-36 border-2 border-[#141413] bg-white p-6 shadow-hard animate-pulse" />
      ) : null}

      {/* MAIN 8/4 GRID */}
      <div className="grid grid-cols-1 gap-6 lg:grid-cols-12">
        {/* LEFT 8 COLS: TOURNAMENTS */}
        <section className="lg:col-span-8 border-2 border-[#141413] bg-white p-4 shadow-hard sm:p-5">
          <div className="mb-4 flex flex-col gap-3 border-b-2 border-[#141413] pb-4">
            <div className="flex items-center justify-between gap-2">
              <h2 className="font-display text-2xl font-extrabold uppercase tracking-tight text-[#141413]">
                TORNEOS DE LA ORGANIZACIÓN
              </h2>
              {org && (
                <span className="font-mono-tabular text-xs font-bold uppercase text-[#5C5A52]">
                  {org.slug}
                </span>
              )}
            </div>

            <div className="flex flex-wrap items-center justify-between gap-3">
              <div className="flex flex-wrap items-center gap-1.5" role="tablist" aria-label="Filtrar por estado">
                {(
                  [
                    ["ALL", `Todos (${counts.ALL})`],
                    ["IN_PROGRESS", `En Vivo (${counts.IN_PROGRESS})`],
                    ["REGISTRATION", `Registro Abierto (${counts.REGISTRATION})`],
                    ["COMPLETED", `Finalizados (${counts.COMPLETED})`],
                  ] as const
                ).map(([key, label]) => (
                  <button
                    key={key}
                    type="button"
                    onClick={() => setStatusFilter(key)}
                    className={cn(
                      "border-2 border-[#141413] px-3 py-1 font-display text-xs font-bold uppercase tracking-wider cursor-pointer transition-colors",
                      statusFilter === key
                        ? "bg-[#141413] text-white"
                        : "bg-white text-[#141413] hover:bg-[#EAE7DF]"
                    )}
                  >
                    {label}
                  </button>
                ))}
              </div>

              <div className="flex flex-wrap items-center gap-1.5">
                <button
                  type="button"
                  onClick={() => setGameFilter("ALL")}
                  className={cn(
                    "border border-[#141413] px-2.5 py-1 font-mono-tabular text-[11px] font-bold uppercase cursor-pointer",
                    gameFilter === "ALL" ? "bg-[#141413] text-white" : "bg-[#F6F5F1] text-[#141413]"
                  )}
                >
                  Todos
                </button>
                {games.map((g) => (
                  <button
                    key={g.id}
                    type="button"
                    onClick={() => setGameFilter(g.id)}
                    className={cn(
                      "border border-[#141413] px-2.5 py-1 font-mono-tabular text-[11px] font-bold uppercase cursor-pointer",
                      gameFilter === g.id ? "bg-[#141413] text-white" : "bg-[#F6F5F1] text-[#141413]"
                    )}
                  >
                    {displayGameName(g)}
                  </button>
                ))}
              </div>
            </div>
          </div>

          <div className="space-y-3">
            {loading ? (
              <div className="py-10 text-center font-mono-tabular text-xs text-[#5C5A52]">
                Cargando torneos...
              </div>
            ) : filteredTournaments.length === 0 ? (
              <div className="border border-dashed border-[#141413] bg-[#F6F5F1] p-6 text-center font-mono-tabular text-xs text-[#5C5A52]">
                No hay torneos que coincidan con el filtro seleccionado.
              </div>
            ) : (
              filteredTournaments.map((t) => {
                const game = gamesById[t.gameId];
                const participants = participantsByTournament[t.id] ?? [];
                const isSf4 = game?.slug.toLowerCase() === "sf4";
                return (
                  <article
                    key={t.id}
                    className="flex flex-col justify-between gap-3 border-2 border-[#141413] bg-[#FAF9F5] p-3.5 transition-colors hover:bg-white sm:flex-row sm:items-center"
                  >
                    <div className="space-y-1.5">
                      <div className="flex flex-wrap items-center gap-2">
                        <h3 className="font-display text-lg font-extrabold uppercase italic tracking-tight text-[#141413]">
                          {t.name}
                        </h3>
                        {t.status === "IN_PROGRESS" && <Badge variant="live">IN_PROGRESS</Badge>}
                        {t.status === "REGISTRATION" && <Badge variant="hazard">REGISTRATION</Badge>}
                        {t.status === "COMPLETED" && <Badge variant="muted">COMPLETED</Badge>}
                        {t.status === "DRAFT" && <Badge variant="default">DRAFT</Badge>}
                      </div>

                      <div className="flex flex-wrap items-center gap-3 font-mono-tabular text-xs text-[#5C5A52]">
                        <span
                          className={cn(
                            "border border-[#141413] px-1.5 py-0.5 text-[10px] font-bold uppercase text-white",
                            isSf4 ? "bg-[#4338CA]" : "bg-[#1D4ED8]"
                          )}
                        >
                          {shortGameTag(game?.slug)}
                        </span>
                        <span className="inline-flex items-center gap-1">
                          <Users className="h-3.5 w-3.5" />
                          {participants.length} Jugadores
                        </span>
                        <span>{t.bracketFormat.replace("_", " ")}</span>
                        {participants.length > 0 && (
                          <div className="flex items-center -space-x-1.5 pl-1">
                            {participants.slice(0, 5).map((p) => {
                              const prof = playersById[p.userId];
                              return prof?.avatarUrl ? (
                                <img
                                  key={p.id}
                                  src={prof.avatarUrl}
                                  alt={prof.gamerTag}
                                  className="h-5 w-5 border border-[#141413] object-cover bg-white"
                                />
                              ) : (
                                <span
                                  key={p.id}
                                  className="inline-flex h-5 w-5 items-center justify-center border border-[#141413] bg-[#EAE7DF] text-[9px] font-bold text-[#141413]"
                                >
                                  {initialsFor(prof?.gamerTag)}
                                </span>
                              );
                            })}
                          </div>
                        )}
                      </div>
                    </div>

                    <div className="flex items-center justify-between gap-4 sm:justify-end">
                      <span className="font-mono-tabular text-[11px] font-bold text-[#5C5A52]">
                        {formatShortDate(t.startsAt || t.createdAt)}
                      </span>
                      <Link
                        href={`/tournaments/${t.id}`}
                        className="inline-flex items-center gap-1.5 border-2 border-[#141413] bg-white px-3 py-1.5 font-display text-xs font-extrabold uppercase tracking-wider text-[#141413] hover:bg-[#141413] hover:text-white"
                      >
                        <span>VER BRACKET</span>
                        <ArrowRight className="h-3.5 w-3.5 text-[#D9381E]" />
                      </Link>
                    </div>
                  </article>
                );
              })
            )}
          </div>
        </section>

        {/* RIGHT 4 COLS: UPSET ALERTS */}
        <aside className="lg:col-span-4 border-2 border-[#141413] bg-white shadow-hard flex flex-col">
          <div className="hazard-bar h-2.5 w-full border-b-2 border-[#141413]" />
          <div className="p-4 sm:p-5 flex-1 flex flex-col">
            <div className="mb-4 flex items-center justify-between border-b-2 border-[#141413] pb-3">
              <h2 className="inline-flex items-center gap-2 font-display text-xl font-extrabold uppercase tracking-tight text-[#141413]">
                <AlertTriangle className="h-4 w-4 text-[#F59E0B]" />
                UPSET ALERTS (ACTIVIDAD RECIENTE)
              </h2>
            </div>

            <div className="space-y-3 flex-1">
              {loading ? (
                <div className="py-8 text-center font-mono-tabular text-xs text-[#5C5A52]">
                  Cargando upsets...
                </div>
              ) : upsets.length === 0 ? (
                <div className="border border-dashed border-[#141413] bg-[#F6F5F1] p-4 text-center font-mono-tabular text-xs text-[#5C5A52]">
                  Sin sorpresas registradas todavía.
                </div>
              ) : (
                upsets.map((u) => {
                  const winnerProf = playersById[u.winner_user_id];
                  const loserProf = playersById[u.loser_user_id];
                  const deltaLabel =
                    u.seed_gap > 0 ? `SEED +${u.seed_gap}` : `ELO +${u.elo_gap}`;
                  return (
                    <div
                      key={u.id}
                      className="border-2 border-[#141413] bg-[#FAF9F5] p-3 space-y-2"
                    >
                      <div className="flex items-center justify-between gap-2">
                        <Badge variant="hazard">UPSET · {deltaLabel}</Badge>
                        <span className="font-mono-tabular text-[11px] text-[#5C5A52]">
                          {formatRelativeTime(u.detected_at)}
                        </span>
                      </div>

                      <div className="flex flex-wrap items-center gap-1.5 font-display text-base font-extrabold uppercase tracking-tight text-[#141413]">
                        {winnerProf?.avatarUrl && (
                          <img
                            src={winnerProf.avatarUrl}
                            alt={u.winner_gamer_tag}
                            className="h-5 w-5 border border-[#141413] object-cover"
                          />
                        )}
                        <span className="text-[#D9381E]">{u.winner_gamer_tag}</span>
                        <span className="text-[#5C5A52]">&gt;</span>
                        {loserProf?.avatarUrl && (
                          <img
                            src={loserProf.avatarUrl}
                            alt={u.loser_gamer_tag}
                            className="h-5 w-5 border border-[#141413] object-cover"
                          />
                        )}
                        <span>{u.loser_gamer_tag}</span>
                      </div>

                      <div className="flex items-center justify-between gap-2 pt-1 font-mono-tabular text-[11px] text-[#5C5A52]">
                        <span className="truncate inline-flex items-center gap-1">
                          <Trophy className="h-3 w-3 shrink-0" />
                          {u.tournament_name}
                        </span>
                        <Link
                          href={`/tournaments/${u.tournament_id}?set=${u.set_id}`}
                          className="shrink-0 font-bold text-[#D9381E] hover:underline"
                        >
                          Ver Set →
                        </Link>
                      </div>
                    </div>
                  );
                })
              )}
            </div>
          </div>
        </aside>
      </div>
    </div>
  );
}
