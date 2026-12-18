import { lazy, Suspense, useRef, useState } from "react";
import { Alert, App, Button, Select, Tabs, Tag, Tooltip } from "antd";
import {
  CodeOutlined,
  ReloadOutlined,
  SendOutlined,
  ClockCircleOutlined,
  DatabaseOutlined,
} from "@ant-design/icons";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { Link, useNavigate, useParams } from "react-router-dom";
import { api } from "../../lib/api";
import { env } from "../../lib/env";
import { normalizeError, type ApiError } from "../../lib/errors";
import { useAuth } from "../auth/useAuth";
import { ProblemSubmissionHistory } from "../submissions/SubmissionHistoryTable";
import { draftKey, draftStore } from "./drafts";
import {
  DifficultyTag,
  ErrorPanel,
  LoadingCard,
} from "../../components/Common";
import { languageNames } from "../../lib/presentation";
import type { Language, ProblemDetail, Template } from "../../lib/types";
const CodeEditor = lazy(() => import("../../components/CodeEditor"));
export function WorkspacePage() {
  const { problemId = "" } = useParams();
  const query = useQuery({
    queryKey: ["public", "problem", problemId],
    queryFn: ({ signal }) => api.problem(problemId, signal),
  });
  const [selected, setSelected] = useState<Language>();
  if (query.isPending) return <LoadingCard />;
  if (query.isError)
    return (
      <ErrorPanel
        error={query.error}
        retry={() => void query.refetch()}
        title="Problem not available"
      />
    );
  const problem = query.data;
  const language =
    selected && problem.languages.includes(selected)
      ? selected
      : problem.languages[0];
  if (!language)
    return (
      <Alert type="error" title="This problem has no enabled languages." />
    );
  return (
    <>
      <div className="workspace-breadcrumb">
        <Link to="/problems">Problems</Link>
        <span>/</span>
        <strong>{problem.title}</strong>
        <Tag>v{problem.version}</Tag>
      </div>
      <div className="workspace-grid">
        <section className="panel problem-panel">
          <div className="flex flex-wrap items-center gap-3">
            <h1>{problem.title}</h1>
            <DifficultyTag value={problem.difficulty} />
          </div>
          <div className="problem-metadata">
            <span>
              <ClockCircleOutlined />
              {problem.timeLimitMs} ms
            </span>
            <span>
              <DatabaseOutlined />
              {problem.memoryLimitMb} MiB
            </span>
          </div>
          <div className="skill-tags">
            {problem.skills.map((skill) => (
              <Tag key={skill.id}>{skill.label}</Tag>
            ))}
          </div>
          <Tabs
            items={[
              {
                key: "statement",
                label: "Description",
                children: (
                  <div className="statement-content">
                    <p className="plain-content">{problem.statement}</p>
                    <h2>Public examples</h2>
                    {problem.examples.length ? (
                      problem.examples.map((example, index) => (
                        <div className="example-card" key={index}>
                          <strong>Example {index + 1}</strong>
                          <label>Input</label>
                          <pre>{example.input}</pre>
                          <label>Expected output</label>
                          <pre>{example.expectedOutput}</pre>
                          {example.explanation && <p>{example.explanation}</p>}
                        </div>
                      ))
                    ) : (
                      <p>No public examples available.</p>
                    )}
                  </div>
                ),
              },
              {
                key: "constraints",
                label: "Constraints",
                children: (
                  <p className="plain-content">
                    {problem.constraints ||
                      "No additional constraints provided."}
                  </p>
                ),
              },
              {
                key: "submissions",
                label: "Submission history",
                destroyOnHidden: true,
                children: (
                  <ProblemSubmissionHistory
                    key={problem.id}
                    problemId={problem.id}
                    title={problem.title}
                  />
                ),
              },
            ]}
          />
        </section>
        <section className="panel editor-panel">
          <div className="editor-toolbar">
            <span>
              <CodeOutlined />
              Code editor
            </span>
            <Select
              aria-label="Code language"
              value={language}
              options={problem.languages.map((value) => ({
                value,
                label: languageNames[value],
              }))}
              onChange={setSelected}
            />
          </div>
          <WorkspaceTemplate
            key={`${problem.id}:${problem.version}:${language}`}
            problem={problem}
            language={language}
            refreshProblem={() => void query.refetch()}
          />
        </section>
      </div>
    </>
  );
}
function WorkspaceTemplate({
  problem,
  language,
  refreshProblem,
}: {
  problem: ProblemDetail;
  language: Language;
  refreshProblem: () => void;
}) {
  const { user } = useAuth();
  const template = useQuery({
    queryKey: ["public", "template", problem.id, problem.version, language],
    queryFn: ({ signal }) => api.template(problem.id, language, signal),
  });
  if (template.isPending) return <LoadingCard />;
  if (template.isError)
    return (
      <ErrorPanel
        error={template.error}
        retry={() => void template.refetch()}
        title="Template unavailable"
      />
    );
  if (template.data.version !== problem.version)
    return (
      <Alert
        type="warning"
        title="A new version was published"
        description="Reload the problem to use its matching template. Your previous in-memory draft is preserved."
        action={<Button onClick={refreshProblem}>Reload problem</Button>}
      />
    );
  return (
    <WorkspaceEditor
      key={user?.id || "guest"}
      problem={problem}
      template={template.data}
      language={language}
    />
  );
}
function WorkspaceEditor({
  problem,
  language,
  template,
}: {
  problem: ProblemDetail;
  language: Language;
  template: Template;
}) {
  const { user } = useAuth();
  const key = draftKey(
    user?.id || "guest",
    problem.id,
    problem.version,
    language,
  );
  const [code, setCode] = useState(() => draftStore.get(key) ?? template.code);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<ApiError>();
  const attempt = useRef<
    | {
        key: string;
        body: { problemId: string; language: Language; sourceCode: string };
      }
    | undefined
  >(undefined);
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { modal } = App.useApp();
  const update = (value: string) => {
    setCode(value);
    draftStore.set(key, value);
  };
  const send = async (retry = false) => {
    if (pending) return;
    if (!retry) {
      if (!code.trim()) {
        setError(
          normalizeError(new Error("Write a solution before submitting.")),
        );
        return;
      }
      if (new TextEncoder().encode(code).length > 65536) {
        setError(normalizeError(new Error("Your solution exceeds 64 KiB.")));
        return;
      }
      attempt.current = {
        key: crypto.randomUUID(),
        body: { problemId: problem.id, language, sourceCode: code },
      };
    }
    const current = attempt.current;
    if (!current) return;
    setPending(true);
    setError(undefined);
    try {
      const accepted = await api.submit(current.body, current.key);
      void queryClient.invalidateQueries({
        queryKey: ["private", user?.id, "history"],
      });
      navigate(`/submissions/${accepted.submissionId}`, {
        state: { title: problem.title, requestedVersion: problem.version },
      });
    } catch (failure) {
      setError(normalizeError(failure));
    } finally {
      setPending(false);
    }
  };
  return (
    <>
      <Suspense
        fallback={<div className="editor-loading">Opening editor…</div>}
      >
        <CodeEditor
          value={code}
          onChange={update}
          language={language}
          pathKey={key}
        />
      </Suspense>
      {template.code === "" && (
        <p className="editor-draft-hint">
          Write the full program. Read stdin and write the answer to stdout.
          {language === "JAVA" && " Use public class Main."}
        </p>
      )}
      <div className="editor-actions">
        <Tooltip title="Reset only this language draft">
          <Button
            aria-label="Reset template"
            icon={<ReloadOutlined />}
            onClick={() =>
              modal.confirm({
                title: "Reset your code?",
                content:
                  template.code === ""
                    ? "This clears your code for the selected language."
                    : "This replaces the current language draft with the published starter template.",
                okText: "Reset template",
                onOk: () => update(template.code),
              })
            }
          >
            Reset
          </Button>
        </Tooltip>
        <span className="editor-draft-hint">
          Saved in this tab ·{" "}
          {new TextEncoder().encode(code).length.toLocaleString()} bytes
        </span>
        {!user ? (
          <Link to="/signin" state={{ from: `/problems/${problem.id}` }}>
            <Button type="primary">Sign in to submit</Button>
          </Link>
        ) : (
          <Tooltip
            title={
              env.submissionMode === "disabled"
                ? "Submission is not enabled. A real evaluator or explicit queued-only mode is required."
                : undefined
            }
          >
            <Button
              type="primary"
              icon={<SendOutlined />}
              loading={pending}
              disabled={
                env.submissionMode === "disabled" ||
                (!!attempt.current && !!error)
              }
              onClick={() => void send()}
            >
              Submit solution
            </Button>
          </Tooltip>
        )}
      </div>
      <div className="workspace-notice">
        {env.submissionMode === "queued-only" ? (
          <Alert
            type="warning"
            showIcon
            title="Queued-only mode"
            description="A submission can be accepted into the queue without receiving a verdict. No production evaluator is configured in this backend phase."
          />
        ) : (
          <p>
            Standard input / standard output. Public examples are references,
            not an executable preview. Hidden tests stay private.
          </p>
        )}
        {error && (
          <div className="mt-4">
            <ErrorPanel error={error} title="Submission not confirmed" />
            {attempt.current && (
              <div className="flex flex-wrap gap-2 mt-3">
                <Button loading={pending} onClick={() => void send(true)}>
                  Retry same submission
                </Button>
                <Button
                  onClick={() =>
                    modal.confirm({
                      title: "Start a new attempt?",
                      content:
                        "The previous request may already have been accepted. A new attempt uses a new idempotency key and can create another submission.",
                      onOk: () => {
                        attempt.current = undefined;
                        setError(undefined);
                      },
                    })
                  }
                >
                  Start a new attempt
                </Button>
              </div>
            )}
          </div>
        )}
      </div>
    </>
  );
}
