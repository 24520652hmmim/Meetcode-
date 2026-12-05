const base = import.meta.env.VITE_API_BASE_URL || "/api/v1";
if (!base.startsWith("/") && !/^https?:\/\//.test(base))
  throw new Error("API base must point to the API Gateway");
if (!base.replace(/\/$/, "").endsWith("/api/v1"))
  throw new Error("API base must end in /api/v1");
const submissionMode = import.meta.env.VITE_SUBMISSION_MODE || "disabled";
if (!["disabled", "queued-only", "evaluation"].includes(submissionMode))
  throw new Error("Invalid submission feature mode");
export const env = {
  apiBase: base.replace(/\/$/, ""),
  demoFeatures: (import.meta.env.VITE_DEMO_FEATURES || "true") === "true",
  submissionMode: submissionMode as "disabled" | "queued-only" | "evaluation",
};
