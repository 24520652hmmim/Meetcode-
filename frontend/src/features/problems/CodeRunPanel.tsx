import { useState } from "react";
import { Alert, Button, Checkbox, Input, Select, Space } from "antd";
import { PlayCircleOutlined } from "@ant-design/icons";
import { ErrorPanel } from "../../components/Common";
import { api } from "../../lib/api";
import { normalizeError, type ApiError } from "../../lib/errors";
import { titleCase } from "../../lib/presentation";
import type { CodeRunResult, Language, ProblemDetail } from "../../lib/types";

type Snapshot = {
  code: string;
  selection: number | "custom";
  stdin: string;
  expectedOutput?: string;
};

export function CodeRunPanel({
  problem,
  language,
  code,
  submitting,
}: {
  problem: ProblemDetail;
  language: Language;
  code: string;
  submitting: boolean;
}) {
  const [selection, setSelection] = useState<number | "custom">(
    problem.examples.length ? 0 : "custom",
  );
  const [stdin, setStdin] = useState("");
  const [compare, setCompare] = useState(false);
  const [expected, setExpected] = useState("");
  const [running, setRunning] = useState(false);
  const [error, setError] = useState<ApiError>();
  const [completed, setCompleted] = useState<{
    snapshot: Snapshot;
    result: CodeRunResult;
  }>();
  const example =
    selection === "custom" ? undefined : problem.examples[selection];
  const snapshot: Snapshot = {
    code,
    selection,
    stdin: example?.input ?? stdin,
    expectedOutput: example
      ? example.expectedOutput
      : compare
        ? expected
        : undefined,
  };
  const stale =
    completed &&
    (completed.snapshot.code !== snapshot.code ||
      completed.snapshot.selection !== snapshot.selection ||
      completed.snapshot.stdin !== snapshot.stdin ||
      completed.snapshot.expectedOutput !== snapshot.expectedOutput);

  const run = async () => {
    if (running || submitting || !code.trim()) return;
    setError(undefined);
    const encoder = new TextEncoder();
    const texts =
      selection === "custom"
        ? [code, stdin, snapshot.expectedOutput ?? ""]
        : [code];
    if (texts.some((value) => encoder.encode(value).length > 65536)) {
      setError(
        normalizeError(
          new Error(
            "Code, input and expected output each have a 64 KiB limit.",
          ),
        ),
      );
      return;
    }
    setRunning(true);
    setCompleted(undefined);
    try {
      const result = await api.runCode({
        problemId: problem.id,
        problemVersion: problem.version,
        language,
        sourceCode: code,
        ...(selection === "custom"
          ? { stdin, expectedOutput: snapshot.expectedOutput }
          : { exampleIndex: selection }),
      });
      setCompleted({ result, snapshot });
    } catch (failure) {
      setError(normalizeError(failure));
    } finally {
      setRunning(false);
    }
  };

  return (
    <Space orientation="vertical" size="middle" className="w-full">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h2 className="m-0 text-lg font-semibold">Test your code</h2>
        <Button
          icon={<PlayCircleOutlined />}
          loading={running}
          disabled={!code.trim() || submitting}
          onClick={() => void run()}
        >
          Run code
        </Button>
      </div>
      <Select
        aria-label="Test input"
        className="w-full"
        value={selection}
        onChange={setSelection}
        options={[
          ...problem.examples.map((_, index) => ({
            value: index,
            label: `Public example ${index + 1}`,
          })),
          { value: "custom", label: "Custom input" },
        ]}
      />
      {example ? (
        <div className="example-card">
          <label>Input</label>
          <pre>{example.input || "(empty)"}</pre>
          <label>Expected output</label>
          <pre>{example.expectedOutput || "(empty)"}</pre>
        </div>
      ) : (
        <Space orientation="vertical" className="w-full">
          <Input.TextArea
            aria-label="Custom stdin"
            placeholder="Standard input (stdin)"
            value={stdin}
            autoSize={{ minRows: 2, maxRows: 8 }}
            onChange={(event) => setStdin(event.target.value)}
          />
          <Checkbox
            checked={compare}
            onChange={(event) => setCompare(event.target.checked)}
          >
            Compare with expected output
          </Checkbox>
          {compare && (
            <Input.TextArea
              aria-label="Expected output"
              placeholder="Expected stdout"
              value={expected}
              autoSize={{ minRows: 2, maxRows: 8 }}
              onChange={(event) => setExpected(event.target.value)}
            />
          )}
        </Space>
      )}
      <div aria-live="polite">
        {error && <ErrorPanel error={error} title="Unable to run code" />}
        {completed && (
          <RunResult
            snapshot={completed.snapshot}
            result={completed.result}
            showSnapshot={!!stale}
          />
        )}
      </div>
    </Space>
  );
}

function RunResult({
  result,
  snapshot,
  showSnapshot,
}: {
  result: CodeRunResult;
  snapshot: Snapshot;
  showSnapshot: boolean;
}) {
  const status =
    result.verdict === "ACCEPTED"
      ? "Output matches"
      : result.verdict === "WRONG_ANSWER"
        ? "Output differs"
        : result.verdict
          ? titleCase(result.verdict)
          : "Run completed";
  const time =
    result.runtimeMs === undefined ? undefined : `${result.runtimeMs} ms`;
  const memory =
    result.memoryKb === undefined ? undefined : `${result.memoryKb} KiB`;
  return (
    <Space orientation="vertical" className="w-full">
      <Alert
        showIcon
        title={status}
        type={
          !result.verdict
            ? "info"
            : result.verdict === "ACCEPTED"
              ? "success"
              : "error"
        }
        description={
          [
            showSnapshot
              ? "Result from the previous code or test input."
              : undefined,
            time,
            memory,
          ]
            .filter(Boolean)
            .join(" · ") || undefined
        }
      />
      <div className="example-card">
        {showSnapshot && (
          <>
            <label>Input used</label>
            <pre>{snapshot.stdin || "(empty)"}</pre>
          </>
        )}
        {snapshot.expectedOutput !== undefined &&
          (showSnapshot || snapshot.selection === "custom") && (
            <>
              <label>Expected output</label>
              <pre>{snapshot.expectedOutput || "(empty)"}</pre>
            </>
          )}
        <label>Actual output</label>
        <pre className="max-h-64 overflow-auto">
          {result.stdout || "(empty)"}
        </pre>
        {result.stdoutTruncated && <p>Output truncated.</p>}
      </div>
    </Space>
  );
}
