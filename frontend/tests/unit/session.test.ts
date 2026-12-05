import { beforeEach, describe, expect, it, vi } from "vitest";
import { authHttp } from "../../src/lib/transport";
import { session } from "../../src/lib/session";
const token = {
  accessToken: "synthetic-access-only",
  expiresIn: 900,
  tokenType: "Bearer",
  user: { id: "user", username: "sample", displayName: "Sample", rating: 1200 },
};
beforeEach(() => {
  session.clear("logout");
  session.beginLogin();
});
describe("in-memory cookie session", () => {
  it("single-flights concurrent refreshes and never stores tokens in browser storage", async () => {
    const post = vi
      .spyOn(authHttp, "post")
      .mockResolvedValue({ data: { success: true, data: token } });
    const values = await Promise.all([
      session.refresh(true),
      session.refresh(true),
      session.refresh(true),
    ]);
    expect(post).toHaveBeenCalledTimes(1);
    expect(post.mock.calls[0][1]).toBeUndefined();
    expect(values).toEqual([
      token.accessToken,
      token.accessToken,
      token.accessToken,
    ]);
    expect(localStorage.length).toBe(0);
    expect(sessionStorage.length).toBe(0);
  });
  it("does not revive a session from a refresh completed after logout", async () => {
    let resolve!: (value: {
      data: { success: boolean; data: typeof token };
    }) => void;
    vi.spyOn(authHttp, "post").mockImplementation(
      () =>
        new Promise((done) => {
          resolve = done;
        }),
    );
    const refresh = session.refresh(true);
    await Promise.resolve();
    session.clear("logout");
    resolve({ data: { success: true, data: token } });
    await expect(refresh).rejects.toMatchObject({ code: "CANCELLED" });
    expect(session.token()).toBeUndefined();
  });
});
