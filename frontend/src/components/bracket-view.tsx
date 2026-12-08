"use client";

import React, { useMemo } from "react";
import type { BracketSide, GameCharacter, MatchSet, Participant, PlayerProfile } from "@/lib/types";
import { cn } from "@/lib/utils";

interface BracketViewProps {
  sets: MatchSet[];
  bestOf: number;
  participantsByUserId: Record<string, Participant>;
  playersById: Record<string, PlayerProfile>;
  charactersById: Record<string, GameCharacter>;
  gameId: string;
  selectedSetId: string | null;
  highlightQuery: string;
  zoom: number;
  onSelectSet: (set: MatchSet) => void;
}

const NODE_W = 224;
const NODE_H = 72;
const COL_GAP = 44;
const ROW_GAP = 16;
const HEADER_H = 30;

interface PositionedNode {
  set: MatchSet;
  colIndex: number;
  x: number;
  y: number;
}

function roundLabel(side: BracketSide, round: number, maxRound: number): string {
  if (side === "GRAND_FINALS") {
    return round === 2 ? "GRAND FINALS [RESET]" : "GRAND FINALS";
  }
  if (side === "WINNERS") {
    if (round === maxRound) return "WINNERS FINALS";
    if (round === maxRound - 1) return "WINNERS SEMIS";
    if (round === maxRound - 2) return "WINNERS QUARTERS";
    return `WINNERS R${round}`;
  }
  if (round === maxRound) return "LOSERS FINALS";
  return `LOSERS ROUND ${round}`;
}

function nodeCode(set: MatchSet): string {
  if (set.bracketSide === "GRAND_FINALS") {
    return set.roundNumber === 2 ? "GRAND FINALS [RESET REQUIRED]" : "GF-1";
  }
  const prefix = set.bracketSide === "WINNERS" ? "W" : "L";
  return `${prefix}-R${set.roundNumber}-M${set.matchNumber}`;
}

function layoutColumns(
  columns: Array<{ key: string; label: string; sets: MatchSet[] }>
): { nodes: PositionedNode[]; width: number; height: number } {
  if (columns.length === 0) return { nodes: [], width: 0, height: 0 };

  const positionsById: Record<string, PositionedNode> = {};
  const orderedNodes: PositionedNode[] = [];
  let maxBottom = HEADER_H + NODE_H;

  columns.forEach((col, colIdx) => {
    const x = colIdx * (NODE_W + COL_GAP);
    const sorted = [...col.sets].sort((a, b) => a.matchNumber - b.matchNumber);

    sorted.forEach((set, idx) => {
      let y = HEADER_H + idx * (NODE_H + ROW_GAP);
      if (colIdx > 0) {
        const feeders = orderedNodes.filter(
          (prev) => prev.colIndex < colIdx && prev.set.nextWinnerSetId === set.id
        );
        if (feeders.length >= 2) {
          const minY = Math.min(...feeders.map((f) => f.y));
          const maxY = Math.max(...feeders.map((f) => f.y));
          y = (minY + maxY) / 2;
        } else if (feeders.length === 1) {
          y = feeders[0].y;
        }
      }

      // Prevent overlap with previous node in the same column
      if (idx > 0) {
        const prevInCol = positionsById[sorted[idx - 1].id];
        if (prevInCol && y < prevInCol.y + NODE_H + ROW_GAP) {
          y = prevInCol.y + NODE_H + ROW_GAP;
        }
      }

      const node: PositionedNode = { set, colIndex: colIdx, x, y };
      positionsById[set.id] = node;
      orderedNodes.push(node);
      maxBottom = Math.max(maxBottom, y + NODE_H);
    });
  });

  const width = columns.length * NODE_W + Math.max(0, columns.length - 1) * COL_GAP;
  return { nodes: orderedNodes, width, height: maxBottom + 12 };
}

function BracketSection({
  title,
  columns,
  bestOf,
  participantsByUserId,
  playersById,
  charactersById,
  gameId,
  selectedSetId,
  highlightQuery,
  onSelectSet,
}: {
  title: string;
  columns: Array<{ key: string; label: string; sets: MatchSet[] }>;
  bestOf: number;
  participantsByUserId: Record<string, Participant>;
  playersById: Record<string, PlayerProfile>;
  charactersById: Record<string, GameCharacter>;
  gameId: string;
  selectedSetId: string | null;
  highlightQuery: string;
  onSelectSet: (set: MatchSet) => void;
}) {
  const layout = useMemo(() => layoutColumns(columns), [columns]);
  const nodeMap = useMemo(() => {
    const map: Record<string, PositionedNode> = {};
    for (const n of layout.nodes) map[n.set.id] = n;
    return map;
  }, [layout.nodes]);

  if (layout.nodes.length === 0) return null;

  const q = highlightQuery.trim().toLowerCase();
  const winsNeeded = Math.ceil(bestOf / 2);

  function matchesHighlight(set: MatchSet): boolean {
    if (!q) return false;
    const p1Tag = set.player1UserId ? playersById[set.player1UserId]?.gamerTag ?? "" : "";
    const p2Tag = set.player2UserId ? playersById[set.player2UserId]?.gamerTag ?? "" : "";
    return p1Tag.toLowerCase().includes(q) || p2Tag.toLowerCase().includes(q);
  }

  function resolvePlayerChar(userId: string | null, set: MatchSet, isP1: boolean): string | null {
    if (!userId) return null;
    const lastGame = set.games[set.games.length - 1];
    if (lastGame) {
      const charId = isP1 ? lastGame.p1CharacterId : lastGame.p2CharacterId;
      return charactersById[charId]?.name ?? null;
    }
    const prof = playersById[userId];
    const main = prof?.characters.find((c) => c.gameId === gameId && c.affinity === "MAIN");
    return main?.characterName ?? null;
  }

  return (
    <div className="space-y-2">
      <div className="flex items-center gap-2 border-b-2 border-[#141413] pb-1.5">
        <h3 className="font-display text-lg font-extrabold uppercase tracking-wider text-[#141413]">
          {title}
        </h3>
      </div>

      <div className="overflow-x-auto pb-2">
        <div className="relative" style={{ width: layout.width, height: layout.height }}>
          {/* Round column headers */}
          {columns.map((col, idx) => (
            <div
              key={col.key}
              style={{ left: idx * (NODE_W + COL_GAP), top: 0, width: NODE_W }}
              className="absolute font-mono-tabular text-[11px] font-bold uppercase tracking-wider text-[#5C5A52]"
            >
              {col.label}
            </div>
          ))}

          {/* SVG Elbow Connectors */}
          <svg
            width={layout.width}
            height={layout.height}
            className="pointer-events-none absolute inset-0"
          >
            {layout.nodes.map((node) => {
              const nextId = node.set.nextWinnerSetId;
              if (!nextId) return null;
              const target = nodeMap[nextId];
              if (!target) return null;
              const x1 = node.x + NODE_W;
              const y1 = node.y + NODE_H / 2 + 6;
              const x2 = target.x;
              const y2 = target.y + NODE_H / 2 + 6;
              const midX = x1 + (x2 - x1) / 2;
              const highlighted = q && (matchesHighlight(node.set) || matchesHighlight(target.set));
              return (
                <path
                  key={`${node.set.id}->${target.set.id}`}
                  d={`M ${x1} ${y1} H ${midX} V ${y2} H ${x2}`}
                  fill="none"
                  stroke={highlighted ? "#D9381E" : "#141413"}
                  strokeWidth={highlighted ? 2.5 : 1.5}
                  opacity={q && !highlighted ? 0.25 : 1}
                />
              );
            })}
          </svg>

          {/* Match Set Nodes */}
          {layout.nodes.map(({ set, x, y }) => {
            const isHighlighted = matchesHighlight(set);
            const dimmed = Boolean(q) && !isHighlighted;
            const isReset = set.bracketSide === "GRAND_FINALS" && set.roundNumber === 2;
            const isSelected = selectedSetId === set.id;

            const p1Prof = set.player1UserId ? playersById[set.player1UserId] : undefined;
            const p2Prof = set.player2UserId ? playersById[set.player2UserId] : undefined;
            const p1Seed = set.player1UserId ? participantsByUserId[set.player1UserId]?.seedNumber : null;
            const p2Seed = set.player2UserId ? participantsByUserId[set.player2UserId]?.seedNumber : null;
            const p1Char = resolvePlayerChar(set.player1UserId, set, true);
            const p2Char = resolvePlayerChar(set.player2UserId, set, false);

            const p1Won = set.winnerUserId != null && set.winnerUserId === set.player1UserId;
            const p2Won = set.winnerUserId != null && set.winnerUserId === set.player2UserId;

            return (
              <button
                key={set.id}
                type="button"
                data-testid={`set-node-${set.id}`}
                data-set-status={set.status}
                onClick={() => onSelectSet(set)}
                style={{ left: x, top: y, width: NODE_W, height: NODE_H }}
                className={cn(
                  "absolute flex flex-col justify-between border-2 bg-white text-left transition-all cursor-pointer",
                  isHighlighted || isSelected
                    ? "border-[#D9381E] ring-2 ring-[#D9381E] shadow-[3px_3px_0px_#D9381E]"
                    : "border-[#141413] shadow-hard-sm hover:-translate-x-0.5 hover:-translate-y-0.5",
                  dimmed && "opacity-35"
                )}
              >
                <div
                  className={cn(
                    "flex items-center justify-between px-2 py-0.5 font-mono-tabular text-[9px] font-bold uppercase tracking-wider text-white",
                    isReset ? "hazard-bar text-[#141413]" : "bg-[#141413]"
                  )}
                >
                  <span className={isReset ? "bg-[#141413] px-1 text-[#F59E0B]" : ""}>
                    {nodeCode(set)}
                  </span>
                  <span className={isReset ? "bg-[#141413] px-1 text-white" : "text-[#B8B4A8]"}>
                    {set.status}
                  </span>
                </div>

                {/* Player 1 row */}
                <div
                  className={cn(
                    "flex items-center justify-between gap-1.5 border-b border-[#DCD9D0] px-2 py-1 text-xs",
                    p1Won && "bg-[#FEF2F2] font-bold"
                  )}
                >
                  <div className="flex min-w-0 items-center gap-1.5">
                    <span className="h-3.5 w-1 shrink-0 bg-[#D9381E]" />
                    <span className="font-mono-tabular text-[10px] text-[#5C5A52]">
                      {p1Seed ? `#${String(p1Seed).padStart(2, "0")}` : "--"}
                    </span>
                    <span className="truncate font-display text-xs font-extrabold uppercase text-[#141413]">
                      {p1Prof?.gamerTag ?? "TBD"}
                    </span>
                    {p1Char && (
                      <span className="hidden truncate font-mono-tabular text-[9px] text-[#5C5A52] sm:inline">
                        [{p1Char}]
                      </span>
                    )}
                  </div>
                  <div className="flex shrink-0 items-center gap-1">
                    <div className="flex gap-0.5">
                      {Array.from({ length: winsNeeded }).map((_, idx) => (
                        <span
                          key={idx}
                          className={cn(
                            "h-1.5 w-1.5 rounded-full border border-[#141413]",
                            idx < set.player1Score ? "bg-[#D9381E]" : "bg-white"
                          )}
                        />
                      ))}
                    </div>
                    <span className="w-4 text-right font-mono-tabular text-xs font-extrabold text-[#141413]">
                      {set.player1Score}
                    </span>
                  </div>
                </div>

                {/* Player 2 row */}
                <div
                  className={cn(
                    "flex items-center justify-between gap-1.5 px-2 py-1 text-xs",
                    p2Won && "bg-[#EFF6FF] font-bold"
                  )}
                >
                  <div className="flex min-w-0 items-center gap-1.5">
                    <span className="h-3.5 w-1 shrink-0 bg-[#1D4ED8]" />
                    <span className="font-mono-tabular text-[10px] text-[#5C5A52]">
                      {p2Seed ? `#${String(p2Seed).padStart(2, "0")}` : "--"}
                    </span>
                    <span className="truncate font-display text-xs font-extrabold uppercase text-[#141413]">
                      {p2Prof?.gamerTag ?? (set.status === "COMPLETED" ? "BYE" : "TBD")}
                    </span>
                    {p2Char && (
                      <span className="hidden truncate font-mono-tabular text-[9px] text-[#5C5A52] sm:inline">
                        [{p2Char}]
                      </span>
                    )}
                  </div>
                  <div className="flex shrink-0 items-center gap-1">
                    <div className="flex gap-0.5">
                      {Array.from({ length: winsNeeded }).map((_, idx) => (
                        <span
                          key={idx}
                          className={cn(
                            "h-1.5 w-1.5 rounded-full border border-[#141413]",
                            idx < set.player2Score ? "bg-[#1D4ED8]" : "bg-white"
                          )}
                        />
                      ))}
                    </div>
                    <span className="w-4 text-right font-mono-tabular text-xs font-extrabold text-[#141413]">
                      {set.player2Score}
                    </span>
                  </div>
                </div>
              </button>
            );
          })}
        </div>
      </div>
    </div>
  );
}

export function BracketView({
  sets,
  bestOf,
  participantsByUserId,
  playersById,
  charactersById,
  gameId,
  selectedSetId,
  highlightQuery,
  zoom,
  onSelectSet,
}: BracketViewProps) {
  const { upperColumns, losersColumns } = useMemo(() => {
    const winners = sets.filter((s) => s.bracketSide === "WINNERS");
    const grandFinals = sets.filter((s) => s.bracketSide === "GRAND_FINALS");
    const losers = sets.filter((s) => s.bracketSide === "LOSERS");

    const maxWR = Math.max(0, ...winners.map((s) => s.roundNumber));
    const maxLR = Math.max(0, ...losers.map((s) => s.roundNumber));

    const upper: Array<{ key: string; label: string; sets: MatchSet[] }> = [];
    for (let r = 1; r <= maxWR; r++) {
      upper.push({
        key: `W-${r}`,
        label: roundLabel("WINNERS", r, maxWR),
        sets: winners.filter((s) => s.roundNumber === r),
      });
    }
    const maxGF = Math.max(0, ...grandFinals.map((s) => s.roundNumber));
    for (let r = 1; r <= maxGF; r++) {
      upper.push({
        key: `GF-${r}`,
        label: roundLabel("GRAND_FINALS", r, maxGF),
        sets: grandFinals.filter((s) => s.roundNumber === r),
      });
    }

    const lower: Array<{ key: string; label: string; sets: MatchSet[] }> = [];
    for (let r = 1; r <= maxLR; r++) {
      lower.push({
        key: `L-${r}`,
        label: roundLabel("LOSERS", r, maxLR),
        sets: losers.filter((s) => s.roundNumber === r),
      });
    }

    return { upperColumns: upper, losersColumns: lower };
  }, [sets]);

  if (sets.length === 0) {
    return (
      <div className="border-2 border-[#141413] bg-white p-8 text-center shadow-hard space-y-2">
        <p className="font-display text-xl font-extrabold uppercase tracking-tight text-[#141413]">
          BRACKET PENDIENTE DE INICIO
        </p>
        <p className="font-mono-tabular text-xs text-[#5C5A52]">
          Este torneo aún está en fase de inscripción (REGISTRATION). El árbol de cruces se generará cuando el organizador inicie el torneo.
        </p>
      </div>
    );
  }

  return (
    <div className="border-2 border-[#141413] bg-white p-4 shadow-hard sm:p-5 overflow-hidden">
      <div
        className="space-y-8 origin-top-left transition-transform"
        style={{
          transform: `scale(${zoom / 100})`,
          width: `${100 / (zoom / 100)}%`,
        }}
      >
        <BracketSection
          title="WINNERS BRACKET & GRAND FINALS"
          columns={upperColumns}
          bestOf={bestOf}
          participantsByUserId={participantsByUserId}
          playersById={playersById}
          charactersById={charactersById}
          gameId={gameId}
          selectedSetId={selectedSetId}
          highlightQuery={highlightQuery}
          onSelectSet={onSelectSet}
        />

        {losersColumns.length > 0 && (
          <BracketSection
            title="LOSERS BRACKET"
            columns={losersColumns}
            bestOf={bestOf}
            participantsByUserId={participantsByUserId}
            playersById={playersById}
            charactersById={charactersById}
            gameId={gameId}
            selectedSetId={selectedSetId}
            highlightQuery={highlightQuery}
            onSelectSet={onSelectSet}
          />
        )}
      </div>
    </div>
  );
}
