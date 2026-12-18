// Future, non-executing integration boundary. No endpoint is guessed or called.
export interface BattlePlayer {
  id: string;
  displayName: string;
  rating?: number;
  status: "SOLVING" | "SUBMITTED" | "ACCEPTED" | "DISCONNECTED";
}
export interface BattleSnapshot {
  id: string;
  revision: number;
  state: "WAITING" | "ACTIVE" | "FINISHED";
  serverNow: string;
  endsAt?: string;
  problemId: string;
  players: BattlePlayer[];
}
export interface BattleResult {
  battleId: string;
  outcome: "WIN" | "LOSS" | "DRAW";
  players: { id: string; ratingBefore?: number; ratingAfter?: number }[];
}
export interface BattleAdapter {
  joinQueue(signal: AbortSignal): Promise<void>;
  cancelQueue(): Promise<void>;
  snapshot(id: string, signal: AbortSignal): Promise<BattleSnapshot>;
}
export function acceptSnapshot(
  current: BattleSnapshot | undefined,
  next: BattleSnapshot,
) {
  return !current ||
    (next.id === current.id && next.revision > current.revision)
    ? next
    : current;
}
