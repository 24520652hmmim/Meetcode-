import axios from "axios";
export class ApiError extends Error {
  constructor(
    message: string,
    public status = 0,
    public code = "NETWORK_ERROR",
    public requestId?: string,
    public fields: { field: string; message: string }[] = [],
    public retryAfter?: number,
  ) {
    super(message);
    this.name = "ApiError";
  }
}
export function normalizeError(error: unknown): ApiError {
  if (error instanceof ApiError) return error;
  if (
    axios.isCancel(error) ||
    (error instanceof DOMException && error.name === "AbortError")
  )
    return new ApiError("Request cancelled.", 0, "CANCELLED");
  if (axios.isAxiosError(error)) {
    const body = error.response?.data;
    const safe = body && typeof body === "object" ? body : undefined;
    const message =
      typeof safe?.error?.message === "string"
        ? safe.error.message.slice(0, 240)
        : error.response
          ? "This request could not be completed. Please try again."
          : "MeetCode could not be reached. Check your connection and try again.";
    const retry = Number(error.response?.headers["retry-after"]);
    return new ApiError(
      message,
      error.response?.status || 0,
      safe?.error?.code || "REQUEST_FAILED",
      typeof safe?.requestId === "string" ? safe.requestId : undefined,
      Array.isArray(safe?.error?.details) ? safe.error.details : [],
      retry > 0 ? retry : undefined,
    );
  }
  return new ApiError(
    error instanceof Error
      ? error.message
      : "Something went wrong. Please try again.",
    0,
    "CLIENT_ERROR",
  );
}
