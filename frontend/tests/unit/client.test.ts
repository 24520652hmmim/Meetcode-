import {
  AxiosError,
  AxiosHeaders,
  type AxiosAdapter,
  type AxiosResponse,
} from "axios";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { http, authHttp } from "../../src/lib/transport";
import { session } from "../../src/lib/session";
import { request } from "../../src/lib/client";
const original = http.defaults.adapter;
const token = {
  accessToken: "synthetic-new",
  expiresIn: 900,
  tokenType: "Bearer",
  user: { id: "user", username: "sample", displayName: "Sample", rating: 1200 },
};
beforeEach(() => {
  session.clear("logout");
  session.beginLogin();
  session.login({ ...token, accessToken: "synthetic-old" });
  vi.spyOn(authHttp, "post").mockResolvedValue({
    data: { success: true, data: token },
  });
});
afterEach(() => {
  http.defaults.adapter = original;
});
function adapterWith401() {
  const sent: { key?: string; body: unknown }[] = [];
  const adapter = vi.fn<AxiosAdapter>(async (config) => {
    sent.push({
      key: config.headers.get("Idempotency-Key")?.toString(),
      body: config.data,
    });
    if (sent.length === 1)
      throw new AxiosError(
        "Unauthorized",
        "ERR_BAD_RESPONSE",
        config,
        undefined,
        {
          status: 401,
          statusText: "Unauthorized",
          headers: new AxiosHeaders(),
          config,
          data: {
            error: {
              code: "UNAUTHENTICATED",
              message: "Authentication required",
            },
          },
        },
      );
    return {
      status: 200,
      statusText: "OK",
      headers: new AxiosHeaders(),
      config,
      data: { success: true, data: { ok: true } },
    } satisfies AxiosResponse;
  });
  http.defaults.adapter = adapter;
  return { adapter, sent };
}
describe("safe session recovery", () => {
  it("retries a private GET once after a single refresh", async () => {
    const { adapter } = adapterWith401();
    expect(await request({ url: "/users/me", authRequired: true })).toEqual({
      ok: true,
    });
    expect(adapter).toHaveBeenCalledTimes(2);
    expect(authHttp.post).toHaveBeenCalledTimes(1);
  });
  it("does not replay a non-idempotent admin mutation", async () => {
    const { adapter } = adapterWith401();
    await expect(
      request({
        method: "PATCH",
        url: "/problems/p",
        data: { title: "new" },
        authRequired: true,
      }),
    ).rejects.toMatchObject({ code: "AUTH_RETRY_REQUIRED" });
    expect(adapter).toHaveBeenCalledTimes(1);
  });
  it("preserves submission body and idempotency key on authorized replay", async () => {
    const { sent } = adapterWith401();
    await request({
      method: "POST",
      url: "/submissions",
      data: { problemId: "p", language: "PYTHON", sourceCode: "synthetic" },
      headers: { "Idempotency-Key": "same-intent" },
      authRequired: true,
    });
    expect(sent).toHaveLength(2);
    expect(sent[0]).toEqual(sent[1]);
  });
});
