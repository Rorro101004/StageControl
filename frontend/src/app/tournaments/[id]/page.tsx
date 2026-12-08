"use client";

import React, { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { useParams, useSearchParams } from "next/navigation";
import { AlertTriangle, Eye, Minus, Plus, Search, Tv } from "lucide-react";
import { api, getTournamentStreamUrl } from "@/lib/api";
import { useAuth } from "@/components/auth-provider";
import { buildPlayersMap, displayGameName, formatRelativeTime } from "@/lib/fgc";
import type {
  Game,
  GameCharacter,
  MatchSet,
  Participant,
  PlayerProfile,
  Tournament,
  UpsetAlert,
} from "@/lib/types";
import { BracketView } from "@/components/bracket-view";
import { ReportResultDialog } from "@/components/report-result-dialog";
import { Badge } from "@/components/ui/badge";
import { Button } from "@/components/ui/button";
import { Sheet, SheetContent, SheetHeader, SheetTitle } from "@/components/ui/sheet";
import { cn } from "@/lib/utils";

type SseState = "CONNECTING" | "CONNECTED" | "RECONNECTING";

export default function TournamentDetailPage() {
  const params = useParams<{ id: string }>();
  const searchParams = useSearchParams();
  const tournamentId = params.id;
  const initialSetId = searchParams.get("set");

  const { token, isStaffOrAdmin } = useAuth();
  const [tournament, setTournament] = useState<Tournament | null>(null);
  const [game, setGame] = useState<Game | null>(null);
  const [sets, setSets] = useState<MatchSet[]>([]);
  const [participants, setParticipants] = useState<Participant[]>([]);
  const [playersById, setPlayersById] = useState<Record<string, PlayerProfile>>({});
  const [characters, setCharacters] = useState<GameCharacter[]>([]);
  const [upsets, setUpsets] = useState<UpsetAlert[]>([]);

  const [highlightQuery, setHighlightQuery] = useState("");
  const [zoom, setZoom] = useState(100);
  const [showStream, setShowStream] = useState(true);
  const [showUpsets, setShowUpsets] = useState(true);
  const [sseState, setSseState] = useState<SseState>("CONNECTING");

  const [selectedSet, setSelectedSet] = useState<MatchSet | null>(null);
  const [reportOpen, setReportOpen] = useState(false);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const refreshLiveState = useCallback(async (orgId: string, tId: string) => {
    const [freshSets, freshUpsets] = await Promise.all([
      api.listTournamentSets(orgId, tId),
      api.getTournamentUpsets(tId).catch(() => []),
    ]);
    setSets(freshSets);
    setUpsets(freshUpsets);
    setSelectedSet((prev) => (prev ? freshSets.find((s) => s.id === prev.id) ?? prev : null));
  }, []);

  useEffect(() => {
    let active = true;
    async function loadAll() {
      try {
        const [t, gamesRes, playersRes] = await Promise.all([
          api.getTournamentById(tournamentId),
          api.listGames(),
          api.listPlayers(),
        ]);
        if (!active) return;

        setTournament(t);
        setGame(gamesRes.find((g) => g.id === t.gameId) ?? null);
        setPlayersById(buildPlayersMap(playersRes));

        const [setsRes, partsRes, charsRes, upsetsRes] = await Promise.all([
          api.listTournamentSets(t.organizationId, t.id),
          api.listTournamentParticipants(t.organizationId, t.id),
          api.listCharacters(t.gameId),
          api.getTournamentUpsets(t.id).catch(() => []),
        ]);
        if (!active) return;

        setSets(setsRes);
        setParticipants(partsRes);
        setCharacters(charsRes);
        setUpsets(upsetsRes);

        if (initialSetId) {
          const found = setsRes.find((s) => s.id === initialSetId);
          if (found) setSelectedSet(found);
        }
      } catch (err) {
        if (active) setError(err instanceof Error ? err.message : "No se pudo cargar el torneo");
      } finally {
        if (active) setLoading(false);
      }
    }
    loadAll();
    return () => {
      active = false;
    };
  }, [tournamentId, initialSetId]);

  // Live SSE subscription using browser native EventSource
  useEffect(() => {
    if (!tournament) return;
    setSseState("CONNECTING");
    const es = new EventSource(getTournamentStreamUrl(tournament.id));

    es.onopen = () => setSseState("CONNECTED");
    es.addEventListener("connected", () => setSseState("CONNECTED"));
    es.addEventListener("bracket-update", () => {
      setSseState("CONNECTED");
      refreshLiveState(tournament.organizationId, tournament.id).catch(() => {});
    });
    es.onerror = () => {
      setSseState("RECONNECTING");
    };

    return () => {
      es.close();
    };
  }, [tournament, refreshLiveState]);

  const participantsByUserId = useMemo(() => {
    const map: Record<string, Participant> = {};
    for (const p of participants) map[p.userId] = p;
    return map;
  }, [participants]);

  const charactersById = useMemo(() => {
    const map: Record<string, GameCharacter> = {};
    for (const c of characters) map[c.id] = c;
    return map;
  }, [characters]);

  const featuredSet = useMemo(() => {
    return (
      sets.find((s) => s.status === "READY" && s.player1UserId && s.player2UserId) ??
      [...sets].reverse().find((s) => s.status === "COMPLETED" && s.games.length > 0) ??
      sets[0] ??
      null
    );
  }, [sets]);

  const counterpickInfo = useMemo(() => {
    const target = selectedSet ?? featuredSet;
    if (!target || target.games.length < 2) return null;
    for (let i = 1; i < target.games.length; i++) {
      const prev = target.games[i - 1];
      const curr = target.games[i];
      if (curr.p1CharacterId !== prev.p1CharacterId) {
        return {
          gameNumber: curr.gameNumber,
          from: charactersById[prev.p1CharacterId]?.name ?? "CHAR",
          to: charactersById[curr.p1CharacterId]?.name ?? "CHAR",
        };
      }
      if (curr.p2CharacterId !== prev.p2CharacterId) {
        return {
          gameNumber: curr.gameNumber,
          from: charactersById[prev.p2CharacterId]?.name ?? "CHAR",
          to: charactersById[curr.p2CharacterId]?.name ?? "CHAR",
        };
      }
    }
    return null;
  }, [selectedSet, featuredSet, charactersById]);

  if (loading) {
    return (
      <div className="mx-auto max-w-[1440px] px-4 py-10 font-mono-tabular text-xs text-[#5C5A52]">
        Cargando bracket del torneo...
      </div>
    );
  }

  if (error || !tournament) {
    return (
      <div className="mx-auto max-w-4xl px-4 py-10 space-y-4">
        <div className="border-2 border-[#141413] bg-[#FEF2F2] p-5 font-mono-tabular text-xs text-[#991B1B]">
          {error ?? "Torneo no encontrado"}
        </div>
        <Link href="/" className="font-display text-sm font-bold uppercase underline">
          Volver a torneos
        </Link>
      </div>
    );
  }

  const canReport = isStaffOrAdmin(tournament.organizationId) && Boolean(token);
  const featuredP1 = featuredSet?.player1UserId ? playersById[featuredSet.player1UserId] : undefined;
  const featuredP2 = featuredSet?.player2UserId ? playersById[featuredSet.player2UserId] : undefined;

  return (
    <div className="mx-auto max-w-[1440px] px-4 py-5 space-y-5">
      {/* STICKY BRACKET TOOLBAR */}
      <section className="sticky top-12 z-30 border-2 border-[#141413] bg-[#F6F5F1] p-3.5 shadow-hard-sm">
        <div className="flex flex-col justify-between gap-3 lg:flex-row lg:items-center">
          <div className="space-y-1">
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="font-display text-2xl font-extrabold uppercase italic tracking-tight text-[#141413]">
                {tournament.name}
              </h1>
              <Badge variant="live">{game ? displayGameName(game) : "FGC"}</Badge>
            </div>
            <div className="font-mono-tabular text-[11px] text-[#5C5A52]">
              {tournament.bracketFormat.replace("_", " ")} · {participants.length} PLAYERS · BO{tournament.bestOf}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <div className="relative">
              <Search className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-[#5C5A52]" />
              <input
                type="text"
                aria-label="Highlight Player"
                value={highlightQuery}
                onChange={(e) => setHighlightQuery(e.target.value)}
                placeholder="Highlight Player..."
                className="w-44 border-2 border-[#141413] bg-white py-1 pl-8 pr-2.5 font-mono-tabular text-xs focus:outline-none sm:w-52"
              />
            </div>

            <div className="inline-flex items-center border-2 border-[#141413] bg-white font-mono-tabular text-xs">
              <button
                type="button"
                aria-label="Zoom out"
                onClick={() => setZoom((z) => Math.max(75, z - 10))}
                className="px-2 py-1 hover:bg-[#EAE7DF] cursor-pointer"
              >
                <Minus className="h-3 w-3" />
              </button>
              <span className="border-x border-[#DCD9D0] px-2 py-1 font-bold">{zoom}%</span>
              <button
                type="button"
                aria-label="Zoom in"
                onClick={() => setZoom((z) => Math.min(125, z + 10))}
                className="px-2 py-1 hover:bg-[#EAE7DF] cursor-pointer"
              >
                <Plus className="h-3 w-3" />
              </button>
            </div>

            <button
              type="button"
              onClick={() => setShowStream((v) => !v)}
              className={cn(
                "inline-flex items-center gap-1.5 border-2 border-[#141413] px-2.5 py-1 font-mono-tabular text-[11px] font-bold uppercase cursor-pointer",
                showStream ? "bg-[#141413] text-white" : "bg-white text-[#141413]"
              )}
            >
              <Tv className="h-3.5 w-3.5" /> Stream View
            </button>

            <button
              type="button"
              onClick={() => setShowUpsets((v) => !v)}
              className={cn(
                "inline-flex items-center gap-1.5 border-2 border-[#141413] px-2.5 py-1 font-mono-tabular text-[11px] font-bold uppercase cursor-pointer",
                showUpsets ? "bg-[#141413] text-white" : "bg-white text-[#141413]"
              )}
            >
              <Eye className="h-3.5 w-3.5" /> Upset Feed
            </button>

            <div
              data-testid="sse-status"
              data-sse-state={sseState}
              className={cn(
                "inline-flex items-center gap-1.5 border-2 border-[#141413] px-3 py-1 font-mono-tabular text-[11px] font-extrabold uppercase",
                sseState === "CONNECTED"
                  ? "bg-[#ECFDF5] text-[#059669]"
                  : sseState === "CONNECTING"
                  ? "bg-[#FFFBEB] text-[#B45309]"
                  : "bg-[#FEF2F2] text-[#D9381E]"
              )}
            >
              <span
                className={cn(
                  "h-2 w-2 rounded-full",
                  sseState === "CONNECTED"
                    ? "bg-[#059669] animate-pulse"
                    : sseState === "CONNECTING"
                    ? "bg-[#F59E0B]"
                    : "bg-[#D9381E]"
                )}
              />
              <span>
                SSE LIVE ·{" "}
                {sseState === "CONNECTED"
                  ? "CONECTADO"
                  : sseState === "CONNECTING"
                  ? "CONECTANDO"
                  : "RECONECTANDO"}
              </span>
            </div>
          </div>
        </div>
      </section>

      {/* STREAM DOCK + LIVE UPSET FEED */}
      {(showStream || showUpsets) && (
        <div className="grid grid-cols-1 gap-5 lg:grid-cols-12">
          {showStream && (
            <section
              className={cn(
                "border-2 border-[#141413] bg-white shadow-hard overflow-hidden",
                showUpsets ? "lg:col-span-6" : "lg:col-span-12"
              )}
            >
              <div className="flex items-center justify-between border-b-2 border-[#141413] bg-[#141413] px-3.5 py-2 text-white">
                <div className="flex flex-wrap items-center gap-2 font-mono-tabular text-xs font-bold uppercase">
                  <span className="h-2 w-2 bg-[#D9381E]" />
                  <span>{featuredP1?.gamerTag ?? "P1"} (P1 - RED)</span>
                  <span className="text-[#B8B4A8]">vs</span>
                  <span>{featuredP2?.gamerTag ?? "P2"} (P2 - BLUE)</span>
                </div>
                {featuredSet && (
                  <span className="font-mono-tabular text-xs font-extrabold text-[#F59E0B]">
                    {featuredSet.player1Score} - {featuredSet.player2Score}
                  </span>
                )}
              </div>

              <div className="bg-[#141413] p-3">
                <div className="flex aspect-video w-full flex-col items-center justify-between border border-[#3F3E38] bg-gradient-to-br from-[#1F1D1A] via-[#141413] to-[#291B18] p-4 text-white">
                  <div className="flex w-full items-center justify-between font-mono-tabular text-[11px]">
                    <span className="border border-[#D9381E] bg-[#D9381E] px-2 py-0.5 font-bold">
                      STREAM DOCK
                    </span>
                    <span className="text-[#B8B4A8]">
                      {tournament.streamEmbedUrl ?? "Sin stream configurado"}
                    </span>
                  </div>

                  <div className="flex w-full items-center justify-around gap-4 py-4">
                    <div className="text-center">
                      <div className="font-display text-2xl font-extrabold uppercase text-[#F87171]">
                        {featuredP1?.gamerTag ?? "PLAYER 1"}
                      </div>
                      <div className="font-mono-tabular text-3xl font-extrabold">
                        {featuredSet?.player1Score ?? 0}
                      </div>
                    </div>
                    <div className="border-2 border-[#F59E0B] px-3 py-1 font-display text-xl font-extrabold italic text-[#F59E0B]">
                      VS
                    </div>
                    <div className="text-center">
                      <div className="font-display text-2xl font-extrabold uppercase text-[#60A5FA]">
                        {featuredP2?.gamerTag ?? "PLAYER 2"}
                      </div>
                      <div className="font-mono-tabular text-3xl font-extrabold">
                        {featuredSet?.player2Score ?? 0}
                      </div>
                    </div>
                  </div>

                  {tournament.streamEmbedUrl && (
                    <a
                      href={tournament.streamEmbedUrl}
                      target="_blank"
                      rel="noreferrer"
                      className="border border-white/40 px-3 py-1 font-mono-tabular text-[11px] uppercase hover:bg-white hover:text-[#141413]"
                    >
                      ABRIR STREAM EXTERNO →
                    </a>
                  )}
                </div>
              </div>

              <div className="flex items-center justify-between border-t-2 border-[#141413] bg-[#FAF9F5] px-3.5 py-2 font-mono-tabular text-xs">
                {counterpickInfo ? (
                  <span>
                    <strong>GAME {counterpickInfo.gameNumber}:</strong>{" "}
                    {counterpickInfo.from.toUpperCase()} → {counterpickInfo.to.toUpperCase()}{" "}
                    <span className="text-[#D9381E] font-bold">(Counterpick)</span>
                  </span>
                ) : (
                  <span className="text-[#5C5A52]">
                    Pulsa cualquier nodo del bracket para ver juegos y counterpicks.
                  </span>
                )}
              </div>
            </section>
          )}

          {showUpsets && (
            <section
              className={cn(
                "border-2 border-[#141413] bg-white shadow-hard flex flex-col",
                showStream ? "lg:col-span-6" : "lg:col-span-12"
              )}
            >
              <div className="hazard-bar h-2.5 w-full border-b-2 border-[#141413]" />
              <div className="p-4 flex-1 flex flex-col">
                <h2 className="mb-3 inline-flex items-center gap-2 border-b-2 border-[#141413] pb-2 font-display text-xl font-extrabold uppercase">
                  <AlertTriangle className="h-4 w-4 text-[#F59E0B]" />
                  UPSET ALERTS ({upsets.length})
                </h2>

                {upsets.length === 0 ? (
                  <div className="flex-1 border border-dashed border-[#141413] bg-[#F6F5F1] p-6 text-center font-mono-tabular text-xs text-[#5C5A52]">
                    Sin sorpresas detectadas en este torneo aún.
                  </div>
                ) : (
                  <div className="max-h-64 space-y-2 overflow-y-auto pr-1">
                    {upsets.map((u) => {
                      const targetSet = sets.find((s) => s.id === u.set_id);
                      const scoreText = targetSet
                        ? `${targetSet.player1Score}-${targetSet.player2Score}`
                        : "SET";
                      return (
                        <button
                          key={u.id}
                          type="button"
                          onClick={() => {
                            if (targetSet) setSelectedSet(targetSet);
                          }}
                          className="flex w-full items-center justify-between gap-2 border-2 border-[#141413] bg-[#FAF9F5] px-3 py-2 text-left hover:bg-white cursor-pointer"
                        >
                          <div className="min-w-0">
                            <span className="font-display text-sm font-extrabold uppercase text-[#141413]">
                              <span className="text-[#D9381E]">{u.winner_gamer_tag}</span> &gt;{" "}
                              {u.loser_gamer_tag}
                            </span>
                            <span className="ml-2 font-mono-tabular text-[11px] font-bold text-[#B45309]">
                              ({u.seed_gap > 0 ? `SEED DELTA +${u.seed_gap}` : `ELO +${u.elo_gap}`})
                            </span>
                          </div>
                          <div className="flex shrink-0 items-center gap-2 font-mono-tabular text-xs">
                            <strong>{scoreText}</strong>
                            <span className="text-[10px] text-[#5C5A52]">
                              {formatRelativeTime(u.detected_at)}
                            </span>
                            <span className="inline-flex h-5 w-5 items-center justify-center border border-[#141413] bg-[#F59E0B] text-[10px] font-bold">
                              !
                            </span>
                          </div>
                        </button>
                      );
                    })}
                  </div>
                )}
              </div>
            </section>
          )}
        </div>
      )}

      {/* BRACKET TREE */}
      <BracketView
        sets={sets}
        bestOf={tournament.bestOf}
        participantsByUserId={participantsByUserId}
        playersById={playersById}
        charactersById={charactersById}
        gameId={tournament.gameId}
        selectedSetId={selectedSet?.id ?? null}
        highlightQuery={highlightQuery}
        zoom={zoom}
        onSelectSet={(s) => setSelectedSet(s)}
      />

      {/* SET DETAILS DRAWER (<Sheet>) */}
      <Sheet open={Boolean(selectedSet)} onOpenChange={(open) => !open && setSelectedSet(null)}>
        <SheetContent data-testid="set-details-sheet">
          {selectedSet && (
            <div className="flex h-full flex-col justify-between gap-4">
              <div className="space-y-4 overflow-y-auto pr-1">
                <SheetHeader>
                  <SheetTitle>
                    SET DETAILS · {selectedSet.bracketSide} R{selectedSet.roundNumber}-M
                    {selectedSet.matchNumber}
                  </SheetTitle>
                  <div className="mt-1 flex items-center gap-2 font-mono-tabular text-xs">
                    <Badge variant={selectedSet.status === "COMPLETED" ? "emerald" : "hazard"}>
                      {selectedSet.status}
                    </Badge>
                    <span>
                      {(selectedSet.player1UserId &&
                        playersById[selectedSet.player1UserId]?.gamerTag) ??
                        "TBD"}{" "}
                      ({selectedSet.player1Score}) vs{" "}
                      {(selectedSet.player2UserId &&
                        playersById[selectedSet.player2UserId]?.gamerTag) ??
                        "TBD"}{" "}
                      ({selectedSet.player2Score})
                    </span>
                  </div>
                </SheetHeader>

                <div className="space-y-2.5">
                  {selectedSet.games.length === 0 ? (
                    <div className="border border-dashed border-[#141413] bg-white p-4 font-mono-tabular text-xs text-[#5C5A52]">
                      Este set aún no tiene games reportados.
                    </div>
                  ) : (
                    selectedSet.games.map((g, idx) => {
                      const prev = idx > 0 ? selectedSet.games[idx - 1] : null;
                      const isCounterpick =
                        prev &&
                        (g.p1CharacterId !== prev.p1CharacterId ||
                          g.p2CharacterId !== prev.p2CharacterId);
                      const winnerTag = playersById[g.winnerUserId]?.gamerTag ?? "Winner";
                      return (
                        <div
                          key={g.id}
                          className="border-2 border-[#141413] bg-white p-3 space-y-1.5"
                        >
                          <div className="flex items-center justify-between font-mono-tabular text-xs">
                            <strong>GAME {g.gameNumber}</strong>
                            <div className="flex items-center gap-1.5">
                              {isCounterpick && <Badge variant="hazard">COUNTERPICK</Badge>}
                              <Badge variant="dark">{winnerTag} WON</Badge>
                            </div>
                          </div>
                          <div className="flex items-center justify-between font-mono-tabular text-xs text-[#5C5A52]">
                            <span className="text-[#D9381E] font-bold">
                              P1: {charactersById[g.p1CharacterId]?.name ?? "—"}
                            </span>
                            <span>vs</span>
                            <span className="text-[#1D4ED8] font-bold">
                              P2: {charactersById[g.p2CharacterId]?.name ?? "—"}
                            </span>
                          </div>
                        </div>
                      );
                    })
                  )}
                </div>
              </div>

              {canReport &&
                (selectedSet.status === "READY" || selectedSet.status === "IN_PROGRESS") &&
                selectedSet.player1UserId &&
                selectedSet.player2UserId && (
                  <div className="border-t-2 border-[#141413] pt-3">
                    <Button
                      type="button"
                      variant="primary"
                      size="lg"
                      className="w-full"
                      onClick={() => setReportOpen(true)}
                    >
                      REPORTAR RESULTADO
                    </Button>
                  </div>
                )}
            </div>
          )}
        </SheetContent>
      </Sheet>

      {/* REPORT RESULT MODAL (<Dialog>) */}
      {token && tournament && selectedSet && (
        <ReportResultDialog
          open={reportOpen}
          onOpenChange={setReportOpen}
          token={token}
          orgId={tournament.organizationId}
          tournamentId={tournament.id}
          gameId={tournament.gameId}
          bestOf={tournament.bestOf}
          matchSet={selectedSet}
          p1={selectedSet.player1UserId ? playersById[selectedSet.player1UserId] : undefined}
          p2={selectedSet.player2UserId ? playersById[selectedSet.player2UserId] : undefined}
          characters={characters}
          onReported={() => refreshLiveState(tournament.organizationId, tournament.id)}
        />
      )}
    </div>
  );
}
