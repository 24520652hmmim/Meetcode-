export function byteLimit(max: number) {
  return {
    validator: (_: unknown, value?: string) =>
      new TextEncoder().encode(value || "").length <= max
        ? Promise.resolve()
        : Promise.reject(
            new Error(`Use at most ${max.toLocaleString()} UTF-8 bytes.`),
          ),
  };
}
export async function validateTestFile(file: File | undefined) {
  if (!file) throw new Error("Choose an input and expected output file.");
  if (file.size > 1048576)
    throw new Error("Each test file must be at most 1 MiB.");
  const text = new TextDecoder("utf-8", { fatal: true }).decode(
    await file.arrayBuffer(),
  );
  if (text.includes("\0"))
    throw new Error("Test files cannot contain NUL bytes.");
}
