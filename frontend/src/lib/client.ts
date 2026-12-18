import type { AxiosRequestConfig } from "axios";
import { http } from "./transport";
import { session } from "./session";
import { ApiError, normalizeError } from "./errors";
import type { ApiEnvelope } from "./types";

declare module "axios" {
  interface AxiosRequestConfig {
    authRequired?: boolean;
    sessionRetried?: boolean;
  }
}
http.interceptors.request.use(async (config) => {
  if (config.authRequired) {
    if (!session.fresh()) await session.refresh();
    config.headers.set("Authorization", `Bearer ${session.token()}`);
  }
  return config;
});
http.interceptors.response.use(
  (response) => response,
  async (error) => {
    const config = error.config as AxiosRequestConfig | undefined;
    if (
      error.response?.status !== 401 ||
      !config?.authRequired ||
      config.sessionRetried
    )
      throw normalizeError(error);
    config.sessionRetried = true;
    try {
      const sent = String(
        (config.headers as Record<string, unknown>)?.Authorization || "",
      );
      if (!session.fresh() || sent === `Bearer ${session.token()}`)
        await session.refresh(true);
      const method = config.method?.toUpperCase() || "GET";
      const key = (config.headers as Record<string, unknown>)?.[
        "Idempotency-Key"
      ];
      if (
        !["GET", "HEAD"].includes(method) &&
        !(method === "POST" && !!key && config.url === "/submissions")
      ) {
        throw new ApiError(
          "Session renewed. Review your changes and retry this action.",
          401,
          "AUTH_RETRY_REQUIRED",
        );
      }
      return http.request(config);
    } catch (failure) {
      throw normalizeError(failure);
    }
  },
);
export async function request<T>(config: AxiosRequestConfig): Promise<T> {
  try {
    const response = await http.request<ApiEnvelope<T>>(config);
    if (response.status === 204) return undefined as T;
    if (!response.data?.success)
      throw new ApiError(
        response.data?.error?.message || "Invalid API response.",
        response.status,
        response.data?.error?.code || "INVALID_RESPONSE",
      );
    return response.data.data;
  } catch (error) {
    throw normalizeError(error);
  }
}
