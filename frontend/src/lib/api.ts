import type {
  AuthResponse,
  CharacterAffinity,
  EloHistoryEntry,
  Game,
  GameCharacter,
  LeaderboardEntry,
  MatchSet,
  MatchupsResponse,
  Organization,
  Participant,
  PlayerProfile,
  Tournament,
  UpsetAlert,
  UserInfo,
} from "./types";

export const CORE_API_URL =
  process.env.NEXT_PUBLIC_API_URL?.replace(/\/+$/, "") || "http://localhost:8080";
export const ANALYTICS_API_URL =
  process.env.NEXT_PUBLIC_ANALYTICS_URL?.replace(/\/+$/, "") || "http://localhost:8000";

export class ApiError extends Error {
  status: number;
  constructor(message: string, status: number) {
    super(message);
    this.status = status;
  }
}

async function requestJson<T>(
  baseUrl: string,
  path: string,
  options: RequestInit & { token?: string | null } = {}
): Promise<T> {
  const { token, headers, ...rest } = options;
  const mergedHeaders = new Headers(headers);
  if (token) {
    mergedHeaders.set("Authorization", `Bearer ${token}`);
  }
  if (rest.body && !(rest.body instanceof FormData) && !mergedHeaders.has("Content-Type")) {
    mergedHeaders.set("Content-Type", "application/json");
  }

  const res = await fetch(`${baseUrl}${path}`, {
    ...rest,
    headers: mergedHeaders,
    cache: "no-store",
  });

  if (!res.ok) {
    let message = `HTTP ${res.status}`;
    try {
      const body = await res.json();
      message = body?.detail || body?.title || message;
    } catch {
      // ignore non-JSON error payloads
    }
    throw new ApiError(message, res.status);
  }
  return res.json() as Promise<T>;
}

export function getTournamentStreamUrl(tournamentId: string): string {
  return `${CORE_API_URL}/api/v1/tournaments/${tournamentId}/stream`;
}

export const api = {
  // Auth
  login: (email: string, password: string) =>
    requestJson<AuthResponse>(CORE_API_URL, "/api/v1/auth/login", {
      method: "POST",
      body: JSON.stringify({ email, password }),
    }),

  me: (token: string) =>
    requestJson<UserInfo>(CORE_API_URL, "/api/v1/auth/me", { token }),

  // Catalog
  listGames: () => requestJson<Game[]>(CORE_API_URL, "/api/v1/games"),

  listCharacters: (gameId: string) =>
    requestJson<GameCharacter[]>(CORE_API_URL, `/api/v1/games/${gameId}/characters`),

  // Organizations & Tournaments
  listOrganizations: () =>
    requestJson<Organization[]>(CORE_API_URL, "/api/v1/organizations"),

  listOrgTournaments: (orgId: string) =>
    requestJson<Tournament[]>(CORE_API_URL, `/api/v1/organizations/${orgId}/tournaments`),

  getTournamentById: (tournamentId: string) =>
    requestJson<Tournament>(CORE_API_URL, `/api/v1/tournaments/${tournamentId}`),

  listTournamentSets: (orgId: string, tournamentId: string) =>
    requestJson<MatchSet[]>(
      CORE_API_URL,
      `/api/v1/organizations/${orgId}/tournaments/${tournamentId}/sets`
    ),

  listTournamentParticipants: (orgId: string, tournamentId: string) =>
    requestJson<Participant[]>(
      CORE_API_URL,
      `/api/v1/organizations/${orgId}/tournaments/${tournamentId}/participants`
    ),

  reportSetResult: (
    token: string,
    orgId: string,
    tournamentId: string,
    setId: string,
    games: Array<{ p1CharacterId: string; p2CharacterId: string; winnerUserId: string }>
  ) =>
    requestJson<MatchSet>(
      CORE_API_URL,
      `/api/v1/organizations/${orgId}/tournaments/${tournamentId}/sets/${setId}/result`,
      {
        method: "POST",
        token,
        body: JSON.stringify({ games }),
      }
    ),

  // Players
  listPlayers: (params?: { q?: string; country?: string; gameId?: string; characterId?: string }) => {
    const qs = new URLSearchParams();
    if (params?.q) qs.set("q", params.q);
    if (params?.country) qs.set("country", params.country);
    if (params?.gameId) qs.set("gameId", params.gameId);
    if (params?.characterId) qs.set("characterId", params.characterId);
    const suffix = qs.toString() ? `?${qs.toString()}` : "";
    return requestJson<PlayerProfile[]>(CORE_API_URL, `/api/v1/players${suffix}`);
  },

  getPlayer: (userId: string) =>
    requestJson<PlayerProfile>(CORE_API_URL, `/api/v1/players/${userId}`),

  updateMyProfile: (
    token: string,
    payload: { countryCode?: string | null; teamTag?: string | null; bio?: string | null }
  ) =>
    requestJson<PlayerProfile>(CORE_API_URL, "/api/v1/players/me/profile", {
      method: "PUT",
      token,
      body: JSON.stringify(payload),
    }),

  updateMyCharacters: (
    token: string,
    gameId: string,
    characters: Array<{ characterId: string; affinity: CharacterAffinity }>
  ) =>
    requestJson<PlayerProfile>(CORE_API_URL, "/api/v1/players/me/characters", {
      method: "PUT",
      token,
      body: JSON.stringify({ gameId, characters }),
    }),

  uploadMyAvatar: (token: string, file: File) => {
    const form = new FormData();
    form.append("file", file);
    return requestJson<PlayerProfile>(CORE_API_URL, "/api/v1/players/me/avatar", {
      method: "POST",
      token,
      body: form,
    });
  },

  // Analytics Worker (:8000)
  getLeaderboard: async (gameId: string, limit = 50): Promise<LeaderboardEntry[]> => {
    const res = await requestJson<{ game_id: string; entries: LeaderboardEntry[] }>(
      ANALYTICS_API_URL,
      `/api/v1/leaderboards/${gameId}?limit=${limit}`
    );
    return res.entries;
  },

  getMatchups: (gameId: string) =>
    requestJson<MatchupsResponse>(ANALYTICS_API_URL, `/api/v1/games/${gameId}/matchups`),

  getPlayerEloHistory: async (
    userId: string,
    gameId?: string,
    limit = 50
  ): Promise<EloHistoryEntry[]> => {
    const qs = new URLSearchParams({ limit: String(limit) });
    if (gameId) qs.set("game_id", gameId);
    const res = await requestJson<{ user_id: string; entries: EloHistoryEntry[] }>(
      ANALYTICS_API_URL,
      `/api/v1/players/${userId}/elo-history?${qs.toString()}`
    );
    return res.entries;
  },

  getTournamentUpsets: async (tournamentId: string, limit = 50): Promise<UpsetAlert[]> => {
    const res = await requestJson<{ tournament_id: string; upsets: UpsetAlert[] }>(
      ANALYTICS_API_URL,
      `/api/v1/tournaments/${tournamentId}/upsets?limit=${limit}`
    );
    return res.upsets;
  },

  listUpsets: async (params?: {
    organizationId?: string;
    tournamentId?: string;
    limit?: number;
  }): Promise<UpsetAlert[]> => {
    const qs = new URLSearchParams();
    if (params?.organizationId) qs.set("organization_id", params.organizationId);
    if (params?.tournamentId) qs.set("tournament_id", params.tournamentId);
    if (params?.limit) qs.set("limit", String(params.limit));
    const suffix = qs.toString() ? `?${qs.toString()}` : "";
    const res = await requestJson<{ upsets: UpsetAlert[] }>(
      ANALYTICS_API_URL,
      `/api/v1/upsets${suffix}`
    );
    return res.upsets;
  },
};
