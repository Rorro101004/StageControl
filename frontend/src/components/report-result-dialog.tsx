"use client";

import React, { useEffect, useState } from "react";
import { Plus, Trash2 } from "lucide-react";
import { api } from "@/lib/api";
import type { GameCharacter, MatchSet, PlayerProfile } from "@/lib/types";
import { Dialog, DialogContent, DialogHeader, DialogTitle } from "@/components/ui/dialog";
import { Button } from "@/components/ui/button";

interface ReportResultDialogProps {
  open: boolean;
  onOpenChange: (open: boolean) => void;
  token: string;
  orgId: string;
  tournamentId: string;
  gameId: string;
  bestOf: number;
  matchSet: MatchSet | null;
  p1?: PlayerProfile;
  p2?: PlayerProfile;
  characters: GameCharacter[];
  onReported: () => void;
}

interface GameRow {
  p1CharacterId: string;
  p2CharacterId: string;
  winnerUserId: string;
}

export function ReportResultDialog({
  open,
  onOpenChange,
  token,
  orgId,
  tournamentId,
  gameId,
  bestOf,
  matchSet,
  p1,
  p2,
  characters,
  onReported,
}: ReportResultDialogProps) {
  const [rows, setRows] = useState<GameRow[]>([]);
  const [error, setError] = useState<string | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    if (!open || !matchSet || !matchSet.player1UserId || !matchSet.player2UserId || characters.length === 0) {
      return;
    }
    const p1Main =
      p1?.characters.find((c) => c.gameId === gameId && c.affinity === "MAIN")?.characterId ??
      characters[0].id;
    const p2Main =
      p2?.characters.find((c) => c.gameId === gameId && c.affinity === "MAIN")?.characterId ??
      characters[Math.min(1, characters.length - 1)].id;

    const initialCount = Math.ceil(bestOf / 2);
    const p1Id = matchSet.player1UserId;
    setRows(
      Array.from({ length: initialCount }, () => ({
        p1CharacterId: p1Main,
        p2CharacterId: p2Main,
        winnerUserId: p1Id,
      }))
    );
    setError(null);
  }, [open, matchSet, bestOf, characters, p1, p2, gameId]);

  if (!matchSet || !matchSet.player1UserId || !matchSet.player2UserId) {
    return null;
  }

  const p1Id = matchSet.player1UserId;
  const p2Id = matchSet.player2UserId;
  const p1Score = rows.filter((r) => r.winnerUserId === p1Id).length;
  const p2Score = rows.filter((r) => r.winnerUserId === p2Id).length;

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault();
    if (!matchSet) return;
    if (p1Score === p2Score) {
      setError("El set no puede terminar en empate.");
      return;
    }
    setSubmitting(true);
    setError(null);
    try {
      await api.reportSetResult(token, orgId, tournamentId, matchSet.id, rows);
      onOpenChange(false);
      onReported();
    } catch (err) {
      setError(err instanceof Error ? err.message : "No se pudo reportar el resultado");
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent>
        <DialogHeader>
          <DialogTitle>REPORTAR RESULTADO · BO{bestOf}</DialogTitle>
          <p className="mt-1 font-mono-tabular text-xs text-[#5C5A52]">
            {p1?.gamerTag ?? "P1"} ({p1Score}) vs {p2?.gamerTag ?? "P2"} ({p2Score})
          </p>
        </DialogHeader>

        <form onSubmit={handleSubmit} className="mt-4 space-y-3">
          {rows.map((row, idx) => (
            <div
              key={idx}
              className="border-2 border-[#141413] bg-[#FAF9F5] p-3 space-y-2"
            >
              <div className="flex items-center justify-between">
                <span className="font-mono-tabular text-xs font-bold uppercase">
                  GAME {idx + 1}
                </span>
                {rows.length > 1 && (
                  <button
                    type="button"
                    onClick={() => setRows((prev) => prev.filter((_, i) => i !== idx))}
                    className="inline-flex items-center gap-1 font-mono-tabular text-[11px] text-[#D9381E] hover:underline cursor-pointer"
                  >
                    <Trash2 className="h-3 w-3" /> Quitar
                  </button>
                )}
              </div>

              <div className="grid grid-cols-2 gap-2">
                <div>
                  <label className="block font-mono-tabular text-[10px] font-bold uppercase text-[#D9381E]">
                    {p1?.gamerTag ?? "P1"} Personaje
                  </label>
                  <select
                    aria-label={`Game ${idx + 1} P1 Personaje`}
                    value={row.p1CharacterId}
                    onChange={(e) =>
                      setRows((prev) =>
                        prev.map((r, i) => (i === idx ? { ...r, p1CharacterId: e.target.value } : r))
                      )
                    }
                    className="mt-1 w-full border border-[#141413] bg-white px-2 py-1 font-mono-tabular text-xs"
                  >
                    {characters.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.name}
                      </option>
                    ))}
                  </select>
                </div>

                <div>
                  <label className="block font-mono-tabular text-[10px] font-bold uppercase text-[#1D4ED8]">
                    {p2?.gamerTag ?? "P2"} Personaje
                  </label>
                  <select
                    aria-label={`Game ${idx + 1} P2 Personaje`}
                    value={row.p2CharacterId}
                    onChange={(e) =>
                      setRows((prev) =>
                        prev.map((r, i) => (i === idx ? { ...r, p2CharacterId: e.target.value } : r))
                      )
                    }
                    className="mt-1 w-full border border-[#141413] bg-white px-2 py-1 font-mono-tabular text-xs"
                  >
                    {characters.map((c) => (
                      <option key={c.id} value={c.id}>
                        {c.name}
                      </option>
                    ))}
                  </select>
                </div>
              </div>

              <div className="grid grid-cols-2 gap-2 pt-1">
                <button
                  type="button"
                  onClick={() =>
                    setRows((prev) =>
                      prev.map((r, i) => (i === idx ? { ...r, winnerUserId: p1Id } : r))
                    )
                  }
                  className={`border-2 border-[#141413] py-1 font-display text-xs font-bold uppercase cursor-pointer ${
                    row.winnerUserId === p1Id ? "bg-[#D9381E] text-white" : "bg-white text-[#141413]"
                  }`}
                >
                  GANÓ {p1?.gamerTag ?? "P1"}
                </button>
                <button
                  type="button"
                  onClick={() =>
                    setRows((prev) =>
                      prev.map((r, i) => (i === idx ? { ...r, winnerUserId: p2Id } : r))
                    )
                  }
                  className={`border-2 border-[#141413] py-1 font-display text-xs font-bold uppercase cursor-pointer ${
                    row.winnerUserId === p2Id ? "bg-[#1D4ED8] text-white" : "bg-white text-[#141413]"
                  }`}
                >
                  GANÓ {p2?.gamerTag ?? "P2"}
                </button>
              </div>
            </div>
          ))}

          {rows.length < bestOf && (
            <Button
              type="button"
              variant="secondary"
              size="sm"
              onClick={() =>
                setRows((prev) => [
                  ...prev,
                  {
                    p1CharacterId: prev[prev.length - 1]?.p1CharacterId ?? characters[0].id,
                    p2CharacterId: prev[prev.length - 1]?.p2CharacterId ?? characters[0].id,
                    winnerUserId: p1Id,
                  },
                ])
              }
            >
              <Plus className="h-3.5 w-3.5" />
              AÑADIR GAME
            </Button>
          )}

          {error && (
            <div className="border border-[#141413] bg-[#FEF2F2] px-3 py-1.5 font-mono-tabular text-xs text-[#991B1B]">
              {error}
            </div>
          )}

          <div className="flex justify-end gap-2 border-t-2 border-[#141413] pt-3">
            <Button type="button" variant="secondary" onClick={() => onOpenChange(false)}>
              CANCELAR
            </Button>
            <Button type="submit" variant="primary" disabled={submitting}>
              {submitting ? "ENVIANDO..." : "CONFIRMAR MARCADOR"}
            </Button>
          </div>
        </form>
      </DialogContent>
    </Dialog>
  );
}
