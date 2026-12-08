import type { Game, PlayerProfile, TournamentStatus } from "./types";

export function shortGameTag(slug?: string | null): string {
  if (!slug) return "FGC";
  if (slug.toLowerCase() === "sf4") return "USF4";
  return slug.toUpperCase();
}

export function displayGameName(game: Game): string {
  if (game.slug.toLowerCase() === "sf4") return "Ultra Street Fighter IV";
  return game.name;
}

export function statusLabel(status: TournamentStatus): string {
  switch (status) {
    case "IN_PROGRESS":
      return "IN_PROGRESS";
    case "REGISTRATION":
      return "REGISTRATION";
    case "COMPLETED":
      return "COMPLETED";
    default:
      return "DRAFT";
  }
}

export function formatShortDate(iso?: string | null): string {
  if (!iso) return "—";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "—";
  return d
    .toLocaleDateString("es-ES", { day: "2-digit", month: "short", year: "numeric" })
    .toUpperCase();
}

export function formatRelativeTime(iso?: string | null): string {
  if (!iso) return "Reciente";
  const diffMs = Date.now() - new Date(iso).getTime();
  if (Number.isNaN(diffMs) || diffMs < 0) return "Ahora";
  const mins = Math.floor(diffMs / 60000);
  if (mins < 1) return "Ahora";
  if (mins < 60) return `Hace ${mins} min`;
  const hours = Math.floor(mins / 60);
  if (hours < 24) return `Hace ${hours} h`;
  const days = Math.floor(hours / 24);
  return `Hace ${days} d`;
}

export function initialsFor(tag?: string | null): string {
  if (!tag) return "SC";
  const clean = tag.replace(/[^A-Za-z0-9]/g, "");
  return (clean.slice(0, 2) || "SC").toUpperCase();
}

export function buildPlayersMap(players: PlayerProfile[]): Record<string, PlayerProfile> {
  const map: Record<string, PlayerProfile> = {};
  for (const p of players) {
    map[p.userId] = p;
  }
  return map;
}
