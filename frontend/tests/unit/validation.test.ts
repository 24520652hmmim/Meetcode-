import { describe, expect, it } from "vitest";
import {
  passwordError,
  intendedPath,
} from "../../src/features/auth/validation";
import { catalogParams } from "../../src/lib/api";
import { draftKey, draftStore } from "../../src/features/problems/drafts";
import { pollInterval } from "../../src/features/submissions/polling";
import { isTerminal } from "../../src/lib/presentation";
import {
  acceptSnapshot,
  type BattleSnapshot,
} from "../../src/features/battle/contracts";
describe("backend-aligned validation and privacy boundaries", () => {
  it("validates Unicode code points and BCrypt UTF-8 byte bounds without trimming", () => {
    expect(passwordError("a".repeat(11))).toBeDefined();
    expect(passwordError("a".repeat(12))).toBeUndefined();
    expect(passwordError("😀".repeat(18))).toBeUndefined();
    expect(passwordError("😀".repeat(19))).toBeDefined();
    expect(passwordError(" ".repeat(12))).toBeUndefined();
  });
  it("does not allow an external return URL", () => {
    expect(intendedPath("//evil.test")).toBe("/");
    expect(intendedPath("https://evil.test")).toBe("/");
    expect(intendedPath("/problems/123")).toBe("/problems/123");
  });
  it("encodes repeated skill filters and preserves zero-based paging", () => {
    const params = catalogParams({
      q: "sum",
      skillId: ["math", "array"],
      page: 0,
      size: 20,
    });
    expect(params.getAll("skillId")).toEqual(["math", "array"]);
    expect(params.get("page")).toBe("0");
  });
  it("isolates drafts by user, problem, version and language and clears on logout", () => {
    const key = draftKey("a", "p", 3, "JAVA");
    draftStore.set(key, "private code");
    expect(draftStore.get(draftKey("b", "p", 3, "JAVA"))).toBeUndefined();
    expect(draftStore.get(draftKey("a", "p", 4, "JAVA"))).toBeUndefined();
    expect(draftStore.get(draftKey("a", "p", 3, "PYTHON"))).toBeUndefined();
    draftStore.clear();
    expect(draftStore.get(key)).toBeUndefined();
  });
  it("bounds polling and never treats an unknown state as accepted", () => {
    expect(pollInterval("PENDING", true, false)).toBe(2000);
    expect(pollInterval("QUEUED", true, false, 10)).toBe(8000);
    expect(pollInterval("RUNNING", false, false)).toBe(false);
    expect(pollInterval("RUNNING", true, true)).toBe(false);
    expect(pollInterval("ACCEPTED", true, false)).toBe(false);
    expect(pollInterval("FUTURE_STATUS", true, false)).toBe(false);
    expect(isTerminal("FUTURE_STATUS")).toBe(false);
  });
  it("ignores stale or unrelated battle snapshots", () => {
    const current: BattleSnapshot = {
      id: "demo",
      revision: 4,
      state: "ACTIVE",
      serverNow: new Date().toISOString(),
      problemId: "p",
      players: [],
    };
    expect(acceptSnapshot(current, { ...current, revision: 3 })).toBe(current);
    expect(
      acceptSnapshot(current, { ...current, id: "other", revision: 5 }),
    ).toBe(current);
    expect(acceptSnapshot(current, { ...current, revision: 5 }).revision).toBe(
      5,
    );
  });
});
