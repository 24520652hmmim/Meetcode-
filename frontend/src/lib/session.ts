import { authHttp } from "./transport";
import { ApiError } from "./errors";
import type { ApiEnvelope, TokenResponse } from "./types";

type SessionEvent = "expired" | "logout" | "token";
let accessToken: string | undefined;
let expiresAt = 0;
let epoch = 0;
let suspended = false;
let clearedAt = 0;
let inFlight: Promise<string> | undefined;
let abortRefresh: AbortController | undefined;
const listeners = new Set<(event: SessionEvent) => void>();
const channel =
  typeof window !== "undefined" && typeof window.BroadcastChannel === "function"
    ? new BroadcastChannel("meetcode-session-v1")
    : undefined;
const notify = (event: SessionEvent) =>
  listeners.forEach((listener) => listener(event));
const valid = () => !!accessToken && expiresAt > Date.now() + 5000;
function accept(value: TokenResponse, broadcast = true) {
  if (
    !value ||
    typeof value.accessToken !== "string" ||
    !value.accessToken ||
    !Number.isFinite(value.expiresIn) ||
    value.expiresIn <= 0
  )
    throw new ApiError(
      "Invalid session response.",
      503,
      "INVALID_SESSION_RESPONSE",
    );
  accessToken = value.accessToken;
  expiresAt = Date.now() + value.expiresIn * 1000;
  notify("token");
  if (broadcast)
    channel?.postMessage({
      type: "TOKEN",
      token: accessToken,
      expiresAt,
      sentAt: Date.now(),
    });
}
channel?.addEventListener("message", (event) => {
  const data = event.data;
  if (!data || typeof data !== "object") return;
  if (data.type === "LOGOUT") {
    clear("logout", false);
    return;
  }
  if (data.type === "TOKEN_REQUEST" && valid() && !suspended)
    channel?.postMessage({
      type: "TOKEN",
      token: accessToken,
      expiresAt,
      sentAt: Date.now(),
    });
  if (
    data.type === "TOKEN" &&
    !suspended &&
    typeof data.token === "string" &&
    typeof data.expiresAt === "number" &&
    data.sentAt > clearedAt &&
    data.expiresAt > Date.now() + 5000
  ) {
    accessToken = data.token;
    expiresAt = data.expiresAt;
    notify("token");
  }
});
export async function withSessionLock<T>(
  callback: () => Promise<T>,
): Promise<T> {
  if (typeof navigator !== "undefined" && navigator.locks)
    return navigator.locks.request("meetcode-refresh-cookie", callback);
  return callback(); // Documented single-tab fallback on browsers without Web Locks.
}
function clear(event: "expired" | "logout", broadcast = true) {
  epoch++;
  suspended = true;
  clearedAt = Date.now();
  abortRefresh?.abort();
  accessToken = undefined;
  expiresAt = 0;
  notify(event);
  if (broadcast) channel?.postMessage({ type: "LOGOUT", sentAt: clearedAt });
}
export const session = {
  token: () => accessToken,
  fresh: valid,
  subscribe(listener: (event: SessionEvent) => void) {
    listeners.add(listener);
    return () => {
      listeners.delete(listener);
    };
  },
  beginLogin() {
    epoch++;
    abortRefresh?.abort();
    suspended = false;
  },
  login(value: TokenResponse) {
    epoch++;
    suspended = false;
    accept(value);
  },
  pause() {
    epoch++;
    suspended = true;
    abortRefresh?.abort();
  },
  clear,
  async refresh(force = false): Promise<string> {
    if (!force && valid()) return accessToken!;
    if (suspended)
      throw new ApiError("Sign in to continue.", 401, "SESSION_EXPIRED");
    if (inFlight) return inFlight;
    const generation = epoch;
    const previous = accessToken;
    inFlight = withSessionLock(async () => {
      if (epoch !== generation || suspended)
        throw new ApiError("Request cancelled.", 0, "CANCELLED");
      if (valid() && (!force || accessToken !== previous)) return accessToken!;
      if (channel) {
        channel.postMessage({ type: "TOKEN_REQUEST" });
        await new Promise((resolve) => setTimeout(resolve, 100));
        if (valid() && (!force || accessToken !== previous))
          return accessToken!;
      }
      if (epoch !== generation || suspended)
        throw new ApiError("Request cancelled.", 0, "CANCELLED");
      abortRefresh = new AbortController();
      const response = await authHttp.post<ApiEnvelope<TokenResponse>>(
        "/auth/refresh",
        undefined,
        { signal: abortRefresh.signal },
      );
      if (epoch !== generation || suspended)
        throw new ApiError("Request cancelled.", 0, "CANCELLED");
      if (!response.data.success)
        throw new ApiError("Your session has expired.", 401, "SESSION_EXPIRED");
      accept(response.data.data);
      return accessToken!;
    })
      .catch((error) => {
        if (epoch === generation && !abortRefresh?.signal.aborted)
          clear("expired");
        throw error;
      })
      .finally(() => {
        inFlight = undefined;
        abortRefresh = undefined;
      });
    return inFlight;
  },
};
