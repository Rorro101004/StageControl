"use client";

import React, { useMemo, useState } from "react";
import type { MatchupCell, MatchupCharacter } from "@/lib/types";
import { cn } from "@/lib/utils";

interface MatchupHeatmapProps {
  characters: MatchupCharacter[];
  matchups: MatchupCell[];
}

interface HoveredInfo {
  rowName: string;
  colName: string;
  totalGames: number;
  wins: number;
  winRatePct: string;
}

function cellColorClass(cell?: MatchupCell): string {
  if (!cell || cell.total_games === 0) {
    return "bg-[#FAF9F5] text-[#9E9B91]";
  }
  const pct = cell.win_rate * 100;
  if (pct > 60) return "bg-[#B8F3C8] text-[#064E3B] font-bold";
  if (pct >= 53) return "bg-[#DCFCE7] text-[#14532D] font-semibold";
  if (pct >= 45) return "bg-[#F4F3EE] text-[#141413]";
  if (pct >= 40) return "bg-[#FEE2E2] text-[#7F1D1D]";
  return "bg-[#FECACA] text-[#7F1D1D] font-bold";
}

export function MatchupHeatmap({ characters, matchups }: MatchupHeatmapProps) {
  const [hovered, setHovered] = useState<HoveredInfo | null>(null);

  const cellMap = useMemo(() => {
    const map: Record<string, MatchupCell> = {};
    for (const m of matchups) {
      map[`${m.character_id}:${m.opponent_character_id}`] = m;
    }
    return map;
  }, [matchups]);

  if (characters.length === 0) {
    return (
      <div className="border border-dashed border-[#141413] bg-[#F6F5F1] p-6 text-center font-mono-tabular text-xs text-[#5C5A52]">
        Sin personajes registrados para este título.
      </div>
    );
  }

  return (
    <div className="space-y-3">
      <div className="flex min-h-9 flex-wrap items-center justify-between gap-2">
        <p className="font-mono-tabular text-xs text-[#5C5A52]">
          Fila = Personaje usado · Columna = Oponente · Hover para desglose exacto.
        </p>

        {hovered && (
          <div
            role="status"
            data-testid="matchup-tooltip"
            className="border-2 border-[#141413] bg-white px-3 py-1 font-mono-tabular text-xs font-bold text-[#141413] shadow-hard-sm"
          >
            {hovered.rowName.toUpperCase()} vs {hovered.colName.toUpperCase()} ·{" "}
            {hovered.totalGames > 0
              ? `${hovered.winRatePct}% (${hovered.wins}W - ${hovered.totalGames - hovered.wins}L)`
              : "Sin partidas registradas"}
          </div>
        )}
      </div>

      <div className="overflow-x-auto border-2 border-[#141413] bg-white">
        <table className="w-full border-collapse text-center font-mono-tabular text-xs">
          <thead>
            <tr>
              <th className="sticky left-0 top-0 z-20 border-b-2 border-r-2 border-[#141413] bg-[#141413] px-3 py-2 text-left font-display text-xs font-extrabold uppercase tracking-wider text-white">
                VS
              </th>
              {characters.map((col) => (
                <th
                  key={col.id}
                  className="sticky top-0 z-10 min-w-[78px] border-b-2 border-r border-[#141413] bg-[#EAE7DF] px-2 py-2 font-display text-xs font-extrabold uppercase tracking-wider text-[#141413]"
                >
                  {col.name}
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {characters.map((row) => (
              <tr key={row.id}>
                <th className="sticky left-0 z-10 border-b border-r-2 border-[#141413] bg-[#EAE7DF] px-3 py-2 text-left font-display text-xs font-extrabold uppercase tracking-wider text-[#141413]">
                  {row.name}
                </th>
                {characters.map((col) => {
                  const isMirror = row.id === col.id;
                  if (isMirror) {
                    return (
                      <td
                        key={col.id}
                        aria-label={`${row.name} mirror`}
                        className="mirror-hatch border-b border-r border-[#DCD9D0] px-2 py-2 text-[#5C5A52]"
                      >
                        —
                      </td>
                    );
                  }
                  const cell = cellMap[`${row.id}:${col.id}`];
                  const pctText =
                    cell && cell.total_games > 0 ? `${(cell.win_rate * 100).toFixed(1)}%` : "—";
                  return (
                    <td
                      key={col.id}
                      data-testid={`cell-${row.slug}-${col.slug}`}
                      tabIndex={0}
                      onMouseEnter={() =>
                        setHovered({
                          rowName: row.name,
                          colName: col.name,
                          totalGames: cell?.total_games ?? 0,
                          wins: cell?.wins ?? 0,
                          winRatePct: cell && cell.total_games > 0 ? (cell.win_rate * 100).toFixed(1) : "0.0",
                        })
                      }
                      onFocus={() =>
                        setHovered({
                          rowName: row.name,
                          colName: col.name,
                          totalGames: cell?.total_games ?? 0,
                          wins: cell?.wins ?? 0,
                          winRatePct: cell && cell.total_games > 0 ? (cell.win_rate * 100).toFixed(1) : "0.0",
                        })
                      }
                      className={cn(
                        "border-b border-r border-[#DCD9D0] px-2 py-2 transition-colors hover:outline-2 hover:outline-[#141413] hover:outline-offset-[-2px] cursor-crosshair",
                        cellColorClass(cell)
                      )}
                    >
                      {pctText}
                    </td>
                  );
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>

      <div className="flex flex-wrap items-center justify-center gap-2 pt-1 font-mono-tabular text-[11px] text-[#5C5A52]">
        <span>Winrate vs personaje:</span>
        <span className="border border-[#141413] bg-[#B8F3C8] px-2 py-0.5 text-[#064E3B] font-bold">
          Dominante (&gt;60%)
        </span>
        <span className="border border-[#141413] bg-[#DCFCE7] px-2 py-0.5 text-[#14532D]">
          Favorable (53–60%)
        </span>
        <span className="border border-[#141413] bg-[#F4F3EE] px-2 py-0.5 text-[#141413]">
          Parejo (45–52%)
        </span>
        <span className="border border-[#141413] bg-[#FEE2E2] px-2 py-0.5 text-[#7F1D1D]">
          Desfavorable (40–44%)
        </span>
        <span className="border border-[#141413] bg-[#FECACA] px-2 py-0.5 text-[#7F1D1D] font-bold">
          Muy desfavorable (&lt;40%)
        </span>
      </div>
    </div>
  );
}
