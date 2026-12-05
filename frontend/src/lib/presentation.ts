export const languageNames = { PYTHON: "Python", CPP: "C++", JAVA: "Java" };
export const difficultyOptions = ["EASY", "MEDIUM", "HARD"].map((value) => ({
  value,
  label: value[0] + value.slice(1).toLowerCase(),
}));
export const languageOptions = Object.entries(languageNames).map(
  ([value, label]) => ({ value, label }),
);
export const titleCase = (value: string) =>
  value
    .toLowerCase()
    .split("_")
    .map((word) => word[0]?.toUpperCase() + word.slice(1))
    .join(" ");
export const shortId = (id: string) =>
  id.length > 12 ? `${id.slice(0, 8)}…` : id;
export const dateTime = (value?: string) =>
  value
    ? new Intl.DateTimeFormat("en", {
        dateStyle: "medium",
        timeStyle: "short",
      }).format(new Date(value))
    : "—";
export const isTerminal = (status?: string) =>
  [
    "ACCEPTED",
    "WRONG_ANSWER",
    "TIME_LIMIT_EXCEEDED",
    "MEMORY_LIMIT_EXCEEDED",
    "COMPILATION_ERROR",
    "RUNTIME_ERROR",
    "SYSTEM_ERROR",
  ].includes(status || "");
export const isPending = (status?: string) =>
  ["PENDING", "QUEUED", "RUNNING"].includes(status || "");
