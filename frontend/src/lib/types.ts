export type Language = "PYTHON" | "CPP" | "JAVA";
export type Difficulty = "EASY" | "MEDIUM" | "HARD";
export type Tier = "FUNDAMENTAL" | "INTERMEDIATE" | "ADVANCED";
export interface ApiEnvelope<T> {
  success: boolean;
  data: T;
  error?: {
    code: string;
    message: string;
    details?: { field: string; message: string }[];
  };
  requestId: string;
  timestamp: string;
}
export interface Page<T> {
  items: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
  hasNext: boolean;
  hasPrevious: boolean;
}
export interface OwnProfile {
  id: string;
  username: string;
  email: string;
  displayName: string;
  rating: number;
  roles: string[];
  createdAt: string;
  updatedAt: string;
}
export interface TokenResponse {
  accessToken: string;
  tokenType: string;
  expiresIn: number;
  user: { id: string; username: string; displayName: string; rating: number };
}
export interface Skill {
  id: string;
  label: string;
  tier: Tier;
  active?: boolean;
}
export interface ProblemSummary {
  id: string;
  slug: string;
  version: number;
  title: string;
  difficulty: Difficulty;
  skillIds: string[];
  languages: Language[];
  publishedAt: string;
}
export interface Example {
  input: string;
  expectedOutput: string;
  explanation?: string;
}
export interface ProblemDetail {
  id: string;
  slug: string;
  version: number;
  title: string;
  statement: string;
  constraints: string;
  difficulty: Difficulty;
  skills: Skill[];
  languages: Language[];
  timeLimitMs: number;
  memoryLimitMb: number;
  examples: Example[];
}
export interface Template {
  problemId: string;
  version: number;
  language: Language;
  code: string;
}
export const submissionStates = [
  "PENDING",
  "QUEUED",
  "RUNNING",
  "ACCEPTED",
  "WRONG_ANSWER",
  "TIME_LIMIT_EXCEEDED",
  "MEMORY_LIMIT_EXCEEDED",
  "COMPILATION_ERROR",
  "RUNTIME_ERROR",
  "SYSTEM_ERROR",
] as const;
export type SubmissionStatus = (typeof submissionStates)[number];
export interface CodeRunResult {
  verdict?: Exclude<SubmissionStatus, "PENDING" | "QUEUED" | "RUNNING">;
  stdout: string;
  stdoutTruncated: boolean;
  runtimeMs?: number;
  memoryKb?: number;
}
export interface SubmissionAccepted {
  submissionId: string;
  problemId: string;
  problemVersion: number;
  status: string;
  submittedAt: string;
}
export interface SubmissionHistory {
  id: string;
  problemId: string;
  problemVersion: number;
  language: Language;
  status: string;
  submittedAt: string;
  gradedAt?: string;
}
export interface SubmissionDetail extends SubmissionHistory {
  verdict?: string;
  passedTestCases?: number;
  totalTestCases?: number;
  executionTimeMs?: number;
  memoryUsedKb?: number;
  queuedAt?: string;
  startedAt?: string;
  sourceCode?: string;
}
export interface RatingHistory {
  id: string;
  battleId: string;
  oldRating: number;
  newRating: number;
  createdAt: string;
}
export interface DraftFields {
  title: string;
  statement: string;
  constraints: string;
  difficulty: Difficulty;
  skillIds: string[];
  languages: Language[];
  templates: Partial<Record<Language, string>>;
  timeLimitMs: number;
  memoryLimitMb: number;
  comparisonMode: "EXACT" | "TRIM_TRAILING_WHITESPACE";
}
export interface AdminProblem {
  id: string;
  slug: string;
  status: "DRAFT" | "PUBLISHED" | "ARCHIVED";
  draftRevision: number;
  draft: DraftFields;
  testCaseIds: string[];
  publishedVersion?: number;
  createdAt: string;
  updatedAt: string;
}
export interface AttachedCase {
  testCaseId: string;
  visibility: "PUBLIC" | "HIDDEN";
  draftRevision: number;
}
export interface Published {
  problemId: string;
  version: number;
  draftRevision: number;
  checksum: string;
}

export interface LeaderboardEntry {
  rank: number;
  userId: string;
  username: string;
  displayName: string;
  rating: number;
}

export interface Ranking {
  ranked: boolean;
  rank?: number | null;
  rating?: number | null;
}

export interface BattleView {
  id: string;
  state: "WAITING" | "ACTIVE" | "FINISHED" | "CANCELLED";
  problem: Pick<
    ProblemDetail,
    | "id"
    | "version"
    | "title"
    | "statement"
    | "constraints"
    | "timeLimitMs"
    | "memoryLimitMb"
    | "languages"
  > &
    Partial<Pick<ProblemDetail, "difficulty" | "examples">> & {
      skillIds?: string[];
    };
  participantIds: string[];
  createdAt: string;
  expiresAt?: string | null;
  deadline?: string | null;
  finishedAt?: string | null;
  result?: {
    winnerId?: string | null;
    winnerSubmissionId?: string | null;
    reason: string;
    decidedAt: string;
  } | null;
}

export interface BattleRoom {
  battle: BattleView;
  invitation: string;
}

export interface MatchmakingState {
  state: "IDLE" | "QUEUED" | "RESERVED" | "MATCHED";
  battleId?: string | null;
}

export interface SkillProfile {
  groups: {
    tier: Tier;
    skills: {
      skillId: string;
      label: string;
      solvedCount: number;
      attemptedCount: number;
      masteryScore?: number | null;
    }[];
  }[];
}

export type RecommendationStatus =
  | "PENDING"
  | "RUNNING"
  | "READY"
  | "FAILED"
  | "STALE";

export interface RecommendationRun {
  runId: string;
  status: RecommendationStatus;
}

export interface RecommendationSnapshot {
  runId?: string | null;
  status: RecommendationStatus | "EMPTY";
  stale: boolean;
  source?: "RULE_BASED" | "AI_RERANKED" | null;
  generatedAt?: string;
  items: {
    problemId: string;
    problemVersion: number;
    title: string;
    difficulty: Difficulty;
    skillId: string;
    reason: string;
  }[];
}
