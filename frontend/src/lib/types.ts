export type PlatformRole = "SUPER_ADMIN" | "USER";
export type OrgRole = "ORG_ADMIN" | "STAFF";
export type BracketFormat = "SINGLE_ELIMINATION" | "DOUBLE_ELIMINATION";
export type TournamentStatus = "DRAFT" | "REGISTRATION" | "IN_PROGRESS" | "COMPLETED";
export type BracketSide = "WINNERS" | "LOSERS" | "GRAND_FINALS";
export type MatchSetStatus = "PENDING" | "READY" | "IN_PROGRESS" | "COMPLETED";
export type CharacterAffinity = "MAIN" | "POCKET";

export interface MembershipSummary {
  organizationId: string;
  role: OrgRole;
}

export interface UserInfo {
  id: string;
  email: string;
  gamerTag: string;
  platformRole: PlatformRole;
  memberships: MembershipSummary[];
}

export interface AuthResponse {
  accessToken: string;
  tokenType: string;
  expiresInMs: number;
  user: UserInfo;
}

export interface Organization {
  id: string;
  slug: string;
  name: string;
  ownerUserId: string;
  createdAt: string;
}

export interface Game {
  id: string;
  slug: string;
  name: string;
  active: boolean;
}

export interface GameCharacter {
  id: string;
  gameId: string;
  slug: string;
  name: string;
}

export interface Tournament {
  id: string;
  organizationId: string;
  gameId: string;
  name: string;
  bracketFormat: BracketFormat;
  bestOf: number;
  status: TournamentStatus;
  startsAt: string | null;
  streamEmbedUrl: string | null;
  createdAt: string;
}

export interface Participant {
  id: string;
  tournamentId: string;
  organizationId: string;
  userId: string;
  seedNumber: number | null;
  checkedIn: boolean;
  registeredAt: string;
}

export interface MatchGame {
  id: string;
  gameNumber: number;
  p1CharacterId: string;
  p2CharacterId: string;
  winnerUserId: string;
}

export interface MatchSet {
  id: string;
  tournamentId: string;
  organizationId: string;
  bracketSide: BracketSide;
  roundNumber: number;
  matchNumber: number;
  player1UserId: string | null;
  player2UserId: string | null;
  player1Score: number;
  player2Score: number;
  winnerUserId: string | null;
  status: MatchSetStatus;
  nextWinnerSetId: string | null;
  nextWinnerSlot: number | null;
  nextLoserSetId: string | null;
  nextLoserSlot: number | null;
  completedAt: string | null;
  games: MatchGame[];
}

export interface PlayerCharacter {
  gameId: string;
  characterId: string;
  characterSlug: string | null;
  characterName: string | null;
  affinity: CharacterAffinity;
}

export interface PlayerProfile {
  userId: string;
  gamerTag: string;
  countryCode: string | null;
  teamTag: string | null;
  bio: string | null;
  avatarUrl: string | null;
  updatedAt: string | null;
  characters: PlayerCharacter[];
}

export interface LeaderboardEntry {
  user_id: string;
  gamer_tag: string;
  elo_rating: number;
  matches_played: number;
  wins: number;
  losses: number;
  peak_elo: number;
  updated_at: string;
}

export interface MatchupCharacter {
  id: string;
  slug: string;
  name: string;
}

export interface MatchupCell {
  character_id: string;
  character_slug: string;
  character_name: string;
  opponent_character_id: string;
  opponent_character_slug: string;
  opponent_character_name: string;
  total_games: number;
  wins: number;
  win_rate: number;
  updated_at: string;
}

export interface MatchupsResponse {
  game_id: string;
  characters: MatchupCharacter[];
  matchups: MatchupCell[];
}

export interface EloHistoryEntry {
  id: string;
  game_id: string;
  game_slug: string;
  set_id: string;
  organization_id: string;
  elo_before: number;
  elo_after: number;
  delta: number;
  recorded_at: string;
}

export interface UpsetAlert {
  id: string;
  organization_id: string;
  tournament_id: string;
  tournament_name: string;
  game_id: string;
  set_id: string;
  winner_user_id: string;
  winner_gamer_tag: string;
  loser_user_id: string;
  loser_gamer_tag: string;
  elo_gap: number;
  seed_gap: number;
  detected_at: string;
}
