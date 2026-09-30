// Types of the JSON API (gg.kumite.paper.web.WebModel) and a small hook to load it.
import { useEffect, useState } from 'react';

export interface KitInfo {
  id: string;
  name: string;
  color: string | null;
  ranked: boolean;
  placed: number;
}

/** The ranked kit with the most placed players: where "Leaderboards" leads. */
export function mainRankedKit(server: ServerInfo): KitInfo | undefined {
  return server.kits.filter((kit) => kit.ranked).sort((a, b) => b.placed - a.placed)[0];
}

export interface SeasonInfo {
  id: number;
  name: string;
  active: boolean;
  startsAt: number;
  endsAt: number | null;
}

export interface BeltInfo {
  name: string;
  color: string;
  minRating: number;
}

export interface ServerInfo {
  name: string;
  language: string;
  kits: KitInfo[];
  seasons: SeasonInfo[];
  currentSeason: number | null;
  belts: BeltInfo[];
  placements: number;
}

export interface Record {
  matches: number;
  wins: number;
  losses: number;
  draws: number;
  kills: number;
  deaths: number;
  winRate: number;
  currentStreak: number;
  bestStreak: number;
}

export interface Rating {
  rating: number;
  placed: boolean;
  placementsLeft: number;
  games: number;
  wins: number;
  losses: number;
  peak: number;
  belt: BeltInfo | null;
  position: number | null;
  dan: number | null;
}

export interface KitStanding {
  kit: string;
  record: Record;
  rating: Rating | null;
}

export interface HistoryItem {
  matchId: string;
  kit: string;
  mode: string;
  ranked: boolean;
  endedAt: number;
  durationMs: number;
  result: 'win' | 'loss' | 'draw' | 'aborted';
  opponents: string[];
  ratingBefore: number | null;
  ratingAfter: number | null;
}

export interface RatingPoint {
  at: number;
  rating: number;
}

export interface PlayerProfile {
  uuid: string;
  name: string;
  season: SeasonInfo | null;
  total: Record;
  kits: KitStanding[];
  history: HistoryItem[];
  ratingHistory: { [kit: string]: RatingPoint[] };
  clan: ClanRef | null;
}

export interface ClanRef {
  tag: string;
  name: string;
  color: string | null;
}

export interface ClanSummary {
  tag: string;
  name: string;
  color: string | null;
  rating: number;
  rank: number;
  wars: number;
  wins: number;
  losses: number;
  draws: number;
  members: number;
  strength: number | null;
  leader: PlayerRef;
  createdAt: number;
}

export interface Clans {
  clans: ClanSummary[];
}

export interface ClanMember {
  uuid: string;
  name: string;
  role: 'leader' | 'officer' | 'member';
  joinedAt: number;
}

export interface ClanDuel {
  matchId: string | null;
  player: PlayerRef;
  opponent: PlayerRef;
  result: 'win' | 'loss' | 'draw';
}

export interface ClanWar {
  id: string;
  opponent: ClanRef;
  result: 'win' | 'loss' | 'draw';
  points: number;
  opponentPoints: number;
  kit: string;
  endedAt: number;
  ratingChange: number;
  duels: ClanDuel[];
}

export interface ClanDetail {
  clan: ClanSummary;
  members: ClanMember[];
  wars: ClanWar[];
}

export interface PlayerRef {
  uuid: string;
  name: string;
}

export interface VersusMatch {
  matchId: string;
  kit: string;
  mode: string;
  ranked: boolean;
  endedAt: number;
  durationMs: number;
  result: 'win' | 'loss' | 'draw' | 'aborted';
}

export interface Versus {
  first: PlayerRef;
  second: PlayerRef;
  firstWins: number;
  secondWins: number;
  draws: number;
  matches: VersusMatch[];
}

export interface LivePlayer {
  uuid: string;
  name: string;
  bot: boolean;
}

export interface LiveMatch {
  kit: string;
  mode: string;
  ranked: boolean;
  startedAt: number;
  score: string;
  spectators: number;
  teams: LivePlayer[][];
}

export interface LiveQueue {
  kit: string;
  unranked: number;
  ranked: number;
  duo: number;
}

export interface Live {
  online: number;
  maxPlayers: number;
  matches: LiveMatch[];
  queues: LiveQueue[];
  updatedAt: number;
}

export interface Combat {
  hits: number;
  longestCombo: number;
  damageDealt: number;
  damageTaken: number;
  criticalHits: number;
  potionsThrown: number;
  potionsMissed: number;
  potionAccuracy: number;
  pearlsThrown: number;
  goldenApplesEaten: number;
  arrowsShot: number;
  arrowsHit: number;
  bowAccuracy: number;
  health: number | null;
}

export interface MatchPlayer {
  uuid: string;
  name: string;
  team: number;
  winner: boolean;
  ratingBefore: number | null;
  ratingAfter: number | null;
  combat: Combat;
}

export interface Match {
  id: string;
  kit: string;
  arena: string;
  mode: string;
  ranked: boolean;
  season: SeasonInfo | null;
  startedAt: number;
  endedAt: number;
  durationMs: number;
  endReason: string;
  winnerTeam: number | null;
  teams: MatchPlayer[][];
}

export interface LeaderboardRow {
  position: number;
  uuid: string;
  name: string;
  rating: number;
  belt: BeltInfo | null;
  dan: number | null;
  wins: number;
  losses: number;
}

export interface Leaderboard {
  kit: string;
  season: SeasonInfo;
  placed: number;
  entries: LeaderboardRow[];
}

export interface EventMatch {
  first: PlayerRef | null;
  second: PlayerRef | null;
  winner: PlayerRef | null;
  matchId: string | null;
  bye: boolean;
  running: boolean;
}

export interface EventScore {
  player: PlayerRef;
  points: number;
}

export interface EventSummary {
  id: string;
  type: 'tournament' | 'sumo' | 'koth';
  kit: string;
  host: string;
  status: 'signup' | 'running' | 'finished';
  players: number;
  left: number;
  winner: PlayerRef | null;
  startedAt: number | null;
  endedAt: number | null;
}

export interface Events {
  current: EventSummary | null;
  recent: EventSummary[];
}

export interface EventDetail {
  event: EventSummary;
  players: PlayerRef[];
  rounds: EventMatch[][];
  fights: EventMatch[];
  points: EventScore[];
  target: number | null;
}

export type Loaded<T> =
  | { state: 'loading' }
  | { state: 'missing' }
  | { state: 'error' }
  | { state: 'ready'; data: T };

/** Loads an API path; reloads when the path changes. */
export function useApi<T>(path: string | null): Loaded<T> {
  const [loaded, setLoaded] = useState<Loaded<T>>({ state: 'loading' });
  useEffect(() => {
    if (path === null) {
      return;
    }
    let current = true;
    setLoaded({ state: 'loading' });
    fetch(path, { headers: { Accept: 'application/json' } })
      .then(async (response) => {
        if (!current) return;
        if (response.status === 404) {
          setLoaded({ state: 'missing' });
        } else if (!response.ok) {
          setLoaded({ state: 'error' });
        } else {
          setLoaded({ state: 'ready', data: (await response.json()) as T });
        }
      })
      .catch(() => current && setLoaded({ state: 'error' }));
    return () => {
      current = false;
    };
  }, [path]);
  return loaded;
}

/** Loads an API path again every {@code everyMs} (0: only once); keeps showing the last data while reloading. */
export function usePolling<T>(path: string, everyMs: number): Loaded<T> {
  const [loaded, setLoaded] = useState<Loaded<T>>({ state: 'loading' });
  useEffect(() => {
    let current = true;
    const load = () =>
      fetch(path, { headers: { Accept: 'application/json' } })
        .then(async (response) => {
          if (!current) return;
          if (response.ok) {
            setLoaded({ state: 'ready', data: (await response.json()) as T });
          } else if (response.status === 404) {
            setLoaded({ state: 'missing' });
          }
        })
        .catch(() => current && setLoaded((previous) => (previous.state === 'ready' ? previous : { state: 'error' })));
    load();
    const timer = everyMs > 0 ? window.setInterval(load, everyMs) : undefined;
    return () => {
      current = false;
      window.clearInterval(timer);
    };
  }, [path, everyMs]);
  return loaded;
}

/** The current time, updated every second (for running clocks). */
export function useNow(): number {
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);
  return now;
}

export const avatar = (uuid: string) => `/avatar/${uuid}.png`;
