export function passwordError(value: string) {
  if ([...value].length < 12) return "Use at least 12 characters.";
  if (new TextEncoder().encode(value).length > 72)
    return "Use at most 72 UTF-8 bytes.";
  return undefined;
}
export const usernamePattern = /^[a-z0-9_]{3,32}$/;
export function intendedPath(value: unknown) {
  return typeof value === "string" &&
    value.startsWith("/") &&
    !value.startsWith("//") &&
    !value.startsWith("/signin") &&
    !value.startsWith("/signup")
    ? value
    : "/";
}
