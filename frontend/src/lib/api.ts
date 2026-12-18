import { request } from "./client";
import type {
  AdminProblem,
  BattleRoom,
  BattleView,
  CodeRunResult,
  AttachedCase,
  DraftFields,
  Language,
  LeaderboardEntry,
  MatchmakingState,
  OwnProfile,
  Page,
  ProblemDetail,
  ProblemSummary,
  Published,
  Ranking,
  RatingHistory,
  RecommendationRun,
  RecommendationSnapshot,
  Skill,
  SkillProfile,
  SubmissionAccepted,
  SubmissionDetail,
  SubmissionHistory,
  Template,
  Tier,
} from "./types";
export type Filters = {
  q?: string;
  difficulty?: string;
  skillId?: string[];
  language?: string;
  page?: number;
  size?: number;
  sort?: string;
};
export function catalogParams(filters: Filters) {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(filters)) {
    if (value === undefined || value === "") continue;
    if (Array.isArray(value)) value.forEach((item) => params.append(key, item));
    else params.set(key, String(value));
  }
  return params;
}
export const api = {
  me: (signal?: AbortSignal) =>
    request<OwnProfile>({ url: "/users/me", authRequired: true, signal }),
  patchProfile: (displayName: string) =>
    request<OwnProfile>({
      method: "PATCH",
      url: "/users/me",
      data: { displayName },
      authRequired: true,
    }),
  ratings: (id: string, page: number, signal?: AbortSignal) =>
    request<Page<RatingHistory>>({
      url: `/users/${encodeURIComponent(id)}/rating-history`,
      params: { page, size: 10 },
      authRequired: true,
      signal,
    }),
  problems: (filters: Filters, signal?: AbortSignal) =>
    request<Page<ProblemSummary>>({
      url: "/problems",
      params: catalogParams(filters),
      signal,
    }),
  problem: (id: string, signal?: AbortSignal) =>
    request<ProblemDetail>({
      url: `/problems/${encodeURIComponent(id)}`,
      signal,
    }),
  template: (id: string, language: Language, signal?: AbortSignal) =>
    request<Template>({
      url: `/problems/${encodeURIComponent(id)}/templates/${language}`,
      signal,
    }),
  skills: (admin = false, signal?: AbortSignal) =>
    request<Skill[]>({
      url: admin ? "/admin/skills" : "/skills",
      authRequired: admin,
      signal,
    }),
  submit: (
    body: {
      problemId: string;
      language: Language;
      sourceCode: string;
      battleId?: string;
    },
    key: string,
  ) =>
    request<SubmissionAccepted>({
      method: "POST",
      url: "/submissions",
      data: body,
      headers: { "Idempotency-Key": key },
      authRequired: true,
    }),
  runCode: (
    body: {
      problemId: string;
      problemVersion: number;
      language: Language;
      sourceCode: string;
    } & ({ exampleIndex: number } | { stdin: string; expectedOutput?: string }),
  ) =>
    request<CodeRunResult>({
      method: "POST",
      url: "/code-runs",
      data: body,
      authRequired: true,
      timeout: 95000,
    }),
  submission: (id: string, source = false, signal?: AbortSignal) =>
    request<SubmissionDetail>({
      url: `/submissions/${encodeURIComponent(id)}`,
      params: source ? { includeSource: true } : undefined,
      authRequired: true,
      signal,
    }),
  history: (
    filters: {
      problemId?: string;
      language?: string;
      status?: string;
      page: number;
      size: number;
    },
    signal?: AbortSignal,
  ) =>
    request<Page<SubmissionHistory>>({
      url: "/users/me/submissions",
      params: filters,
      authRequired: true,
      signal,
    }),
  player: (id: string, signal?: AbortSignal) =>
    request<Pick<OwnProfile, "id" | "username" | "displayName">>({
      url: `/users/${encodeURIComponent(id)}`,
      authRequired: true,
      signal,
    }),
  leaderboard: (page: number, size: number, signal?: AbortSignal) =>
    request<Page<LeaderboardEntry>>({
      url: "/leaderboard",
      params: { page, size },
      authRequired: true,
      signal,
    }),
  myRanking: (signal?: AbortSignal) =>
    request<Ranking>({ url: "/users/me/ranking", authRequired: true, signal }),
  battles: (page: number, signal?: AbortSignal) =>
    request<Page<BattleView>>({
      url: "/battles",
      params: { page, size: 10 },
      authRequired: true,
      signal,
    }),
  battle: (id: string, signal?: AbortSignal) =>
    request<BattleView>({
      url: `/battles/${encodeURIComponent(id)}`,
      authRequired: true,
      signal,
    }),
  createBattleRoom: () =>
    request<BattleRoom>({
      method: "POST",
      url: "/battles/rooms",
      authRequired: true,
    }),
  joinBattleRoom: (invitation: string) =>
    request<BattleView>({
      method: "POST",
      url: "/battles/rooms/join",
      data: { invitation },
      authRequired: true,
    }),
  cancelBattle: (id: string) =>
    request<BattleView>({
      method: "POST",
      url: `/battles/${encodeURIComponent(id)}/cancel`,
      authRequired: true,
    }),
  matchmaking: (signal?: AbortSignal) =>
    request<MatchmakingState>({
      url: "/matchmaking",
      authRequired: true,
      signal,
    }),
  joinMatchmaking: () =>
    request<MatchmakingState>({
      method: "POST",
      url: "/matchmaking",
      authRequired: true,
    }),
  leaveMatchmaking: () =>
    request<MatchmakingState>({
      method: "DELETE",
      url: "/matchmaking",
      authRequired: true,
    }),
  skillProfile: (signal?: AbortSignal) =>
    request<SkillProfile>({
      url: "/users/me/skills",
      authRequired: true,
      signal,
    }),
  recommendations: (signal?: AbortSignal) =>
    request<RecommendationSnapshot>({
      url: "/users/me/recommendations",
      authRequired: true,
      signal,
    }),
  refreshRecommendations: () =>
    request<RecommendationRun>({
      method: "POST",
      url: "/users/me/recommendations/refresh",
      data: {},
      authRequired: true,
    }),
  recommendationRun: (id: string, signal?: AbortSignal) =>
    request<RecommendationRun>({
      url: `/users/me/recommendations/runs/${encodeURIComponent(id)}`,
      authRequired: true,
      signal,
    }),
  adminProblems: (page: number, signal?: AbortSignal) =>
    request<Page<AdminProblem>>({
      url: "/admin/problems",
      params: { page, size: 10 },
      authRequired: true,
      signal,
    }),
  adminProblem: (id: string, signal?: AbortSignal) =>
    request<AdminProblem>({
      url: `/admin/problems/${encodeURIComponent(id)}`,
      authRequired: true,
      signal,
    }),
  createProblem: (body: DraftFields & { slug: string }) =>
    request<AdminProblem>({
      method: "POST",
      url: "/problems",
      data: body,
      authRequired: true,
    }),
  patchProblem: (id: string, revision: number, body: DraftFields) =>
    request<AdminProblem>({
      method: "PATCH",
      url: `/problems/${id}`,
      data: body,
      headers: { "If-Match": `"${revision}"` },
      authRequired: true,
    }),
  publish: (id: string, revision: number) =>
    request<Published>({
      method: "POST",
      url: `/problems/${id}/publish`,
      headers: { "If-Match": `"${revision}"` },
      authRequired: true,
    }),
  archive: (id: string, revision: number) =>
    request<void>({
      method: "DELETE",
      url: `/problems/${id}`,
      headers: { "If-Match": `"${revision}"` },
      authRequired: true,
    }),
  uploadCase: (id: string, revision: number, data: FormData) =>
    request<AttachedCase>({
      method: "POST",
      url: `/problems/${id}/test-cases`,
      data,
      headers: { "If-Match": `"${revision}"` },
      authRequired: true,
    }),
  detachCase: (id: string, caseId: string, revision: number) =>
    request<void>({
      method: "DELETE",
      url: `/problems/${id}/test-cases/${caseId}`,
      headers: { "If-Match": `"${revision}"` },
      authRequired: true,
    }),
  createSkill: (body: { id: string; label: string; tier: Tier }) =>
    request<Skill>({
      method: "POST",
      url: "/admin/skills",
      data: body,
      authRequired: true,
    }),
  patchSkill: (id: string, body: { label: string; tier: Tier }) =>
    request<Skill>({
      method: "PATCH",
      url: `/admin/skills/${encodeURIComponent(id)}`,
      data: body,
      authRequired: true,
    }),
  deactivateSkill: (id: string) =>
    request<void>({
      method: "DELETE",
      url: `/admin/skills/${encodeURIComponent(id)}`,
      authRequired: true,
    }),
};
