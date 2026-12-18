import { lazy, Suspense, useEffect, useState } from "react";
import { Alert, Button, Descriptions, Select } from "antd";
import {
  CheckCircleOutlined,
  ClockCircleOutlined,
  CloseCircleOutlined,
  QuestionCircleOutlined,
  CodeOutlined,
} from "@ant-design/icons";
import {
  Link,
  useLocation,
  useParams,
  useSearchParams,
} from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { api } from "../../lib/api";
import { useAuth } from "../auth/useAuth";
import {
  EmptyPanel,
  ErrorPanel,
  LoadingCard,
  PageHeading,
  StatusTag,
} from "../../components/Common";
import {
  dateTime,
  isPending,
  isTerminal,
  languageNames,
  languageOptions,
  titleCase,
} from "../../lib/presentation";
import { submissionStates } from "../../lib/types";
import { useDebounced } from "../../lib/useDebounced";
import { SubmissionHistoryTable } from "./SubmissionHistoryTable";
import { useProblemTitle } from "./useProblemTitle";
import { pollInterval, POLLING_DEADLINE_MS } from "./polling";
const CodeEditor = lazy(() => import("../../components/CodeEditor"));
export function SubmissionHistoryPage() {
  const [params, setParams] = useSearchParams();
  const [problemSearch, setProblemSearch] = useState("");
  const titlePrefix = useDebounced(problemSearch.trim().slice(0, 100));
  const filters = {
    page: Math.max(0, Number(params.get("page")) || 0),
    problemId: params.get("problemId") || undefined,
    language: params.get("language") || undefined,
    status: params.get("status") || undefined,
  };
  const change = (name: string, value?: string) =>
    setParams((previous) => {
      const next = new URLSearchParams(previous);
      if (value) next.set(name, value);
      else next.delete(name);
      if (name !== "page") next.delete("page");
      return next;
    });
  const problemOptions = useQuery({
    queryKey: ["public", "problem-picker", titlePrefix],
    queryFn: ({ signal }) => api.problems({ q: titlePrefix, size: 20 }, signal),
  });
  const selectedProblem = useProblemTitle(filters.problemId);
  const options = problemOptions.data?.items.map(({ id, title }) => ({
    value: id,
    label: title,
  })) ?? [];
  if (filters.problemId && !options.some(({ value }) => value === filters.problemId)) {
    options.unshift({
      value: filters.problemId,
      label: selectedProblem.data ??
        (selectedProblem.isPending ? "Loading problem…" : "Problem unavailable"),
    });
  }
  return (
    <>
      <PageHeading
        title="Your work, in progress"
        subtitle="Every attempt is a step forward. Find all of yours here."
        extra={
          <Link to="/problems">
            <Button type="primary" icon={<CodeOutlined />}>
              Find a problem
            </Button>
          </Link>
        }
      />
      <section className="panel">
        <div className="history-filters">
          <Select
            aria-label="Filter by problem name"
            placeholder="Find a problem by name"
            allowClear
            value={filters.problemId}
            loading={problemOptions.isFetching}
            showSearch={{ filterOption: false, onSearch: setProblemSearch }}
            options={options}
            onChange={(value) => {
              setProblemSearch("");
              change("problemId", value);
            }}
            notFoundContent={problemOptions.isError ? "Problems unavailable" : "No problems found"}
          />
          <Select
            aria-label="Submission status"
            placeholder="All statuses"
            allowClear
            value={filters.status}
            options={submissionStates.map((value) => ({
              value,
              label: titleCase(value),
            }))}
            onChange={(value) => change("status", value)}
          />
          <Select
            aria-label="Submission language"
            placeholder="All languages"
            allowClear
            value={filters.language}
            options={languageOptions}
            onChange={(value) => change("language", value)}
          />
        </div>
        <SubmissionHistoryTable
          {...filters}
          onPageChange={(page) => change("page", page ? String(page) : undefined)}
        />
      </section>
    </>
  );
}
export function SubmissionResultPage() {
  const { submissionId = "" } = useParams();
  const { user } = useAuth();
  const location = useLocation();
  const [visible, setVisible] = useState(
    document.visibilityState === "visible",
  );
  const [timedOut, setTimedOut] = useState(false);
  const [pollEpoch, setPollEpoch] = useState(0);
  const [showSource, setShowSource] = useState(false);
  useEffect(() => {
    const listener = () => setVisible(document.visibilityState === "visible");
    document.addEventListener("visibilitychange", listener);
    return () => document.removeEventListener("visibilitychange", listener);
  }, []);
  useEffect(() => {
    const timer = setTimeout(() => setTimedOut(true), POLLING_DEADLINE_MS);
    return () => clearTimeout(timer);
  }, [submissionId, pollEpoch]);
  const query = useQuery({
    queryKey: ["private", user?.id, "submission", submissionId],
    queryFn: ({ signal }) => api.submission(submissionId, false, signal),
    staleTime: 0,
    refetchInterval: (state) =>
      pollInterval(
        state.state.data?.status,
        visible,
        timedOut,
        state.state.errorUpdateCount,
      ),
    refetchIntervalInBackground: false,
  });
  const problem = useProblemTitle(query.data?.problemId);
  const source = useQuery({
    queryKey: ["private", user?.id, "submission-source", submissionId],
    queryFn: ({ signal }) => api.submission(submissionId, true, signal),
    enabled: showSource,
  });
  if (query.isPending) return <LoadingCard />;
  if (query.isError && !query.data)
    return (
      <ErrorPanel
        error={query.error}
        retry={() => void query.refetch()}
        title="Submission unavailable"
      />
    );
  const result = query.data!;
  const knownTitle = typeof location.state?.title === "string" ? location.state.title : undefined;
  const problemTitle = problem.data ?? knownTitle ??
    (problem.isPending ? "Loading problem…" : "Problem unavailable");
  const pending = isPending(result.status);
  const accepted = result.status === "ACCEPTED";
  return (
    <>
      <PageHeading
        title="Submission result"
        subtitle={`${problemTitle} · ${languageNames[result.language]} · Version ${result.problemVersion}`}
        extra={
          typeof location.state?.battleId === "string" ? (
            <Link to={`/battle/${location.state.battleId}`}>
              <Button>Back to battle</Button>
            </Link>
          ) : (
            <Link to={`/problems/${result.problemId}`}>
              <Button>Back to problem</Button>
            </Link>
          )
        }
      />
      {location.state?.requestedVersion &&
        location.state.requestedVersion !== result.problemVersion && (
          <Alert
            className="mb-4"
            type="info"
            title={`This submission was pinned to the newer published version ${result.problemVersion}.`}
          />
        )}
      <section
        className={`verdict-banner ${accepted ? "accepted" : pending ? "pending" : isTerminal(result.status) ? "other-verdict" : "neutral"}`}
      >
        <span className="verdict-icon">
          {accepted ? (
            <CheckCircleOutlined />
          ) : pending ? (
            <ClockCircleOutlined />
          ) : isTerminal(result.status) ? (
            <CloseCircleOutlined />
          ) : (
            <QuestionCircleOutlined />
          )}
        </span>
        <div>
          <h2>{titleCase(result.status)}</h2>
          <p>
            {accepted
              ? "Your solution passed the evaluated test cases."
              : pending
                ? "Your submission is accepted into the pipeline. A verdict is still on its way."
                : isTerminal(result.status)
                  ? "This is the canonical result for your submission."
                  : "This status is not recognized. Refresh manually for the latest information."}
          </p>
        </div>
        <StatusTag value={result.status} />
      </section>
      {query.isError && (
        <div className="mb-4">
          <ErrorPanel
            error={query.error}
            retry={() => void query.refetch()}
            title="Latest update unavailable; last known status shown"
          />
        </div>
      )}
      {pending && (
        <div className="mb-5">
          <Alert
            type={timedOut ? "warning" : "info"}
            showIcon
            title={
              timedOut
                ? "Still waiting"
                : visible
                  ? "Checking for updates"
                  : "Updates paused while this tab is hidden"
            }
            description={
              timedOut
                ? "Automatic checks have paused. A production evaluator may not be running; your submission has not been marked failed."
                : "A queued submission is not a completed judgment. Checks stop automatically on a terminal result."
            }
            action={
              <Button
                onClick={() => {
                  setTimedOut(false);
                  setPollEpoch((value) => value + 1);
                  void query.refetch();
                }}
              >
                Refresh status
              </Button>
            }
          />
        </div>
      )}
      <div className="result-stats">
        <div className="stat-card">
          <span>Passed cases</span>
          <strong>
            {result.passedTestCases !== undefined &&
            result.totalTestCases !== undefined
              ? `${result.passedTestCases} / ${result.totalTestCases}`
              : "—"}
          </strong>
        </div>
        <div className="stat-card">
          <span>Peak runtime per case</span>
          <strong>
            {result.executionTimeMs === undefined
              ? "—"
              : `${result.executionTimeMs} ms`}
          </strong>
        </div>
        <div className="stat-card">
          <span>Peak memory</span>
          <strong>
            {result.memoryUsedKb === undefined
              ? "—"
              : `${result.memoryUsedKb.toLocaleString()} KiB`}
          </strong>
        </div>
      </div>
      <div className="result-grid">
        <section className="panel">
          <h2>Submission details</h2>
          <Descriptions
            column={1}
            items={[
              {
                key: "submitted-by",
                label: "Submitted by",
                children: user?.displayName || user?.username,
              },
              {
                key: "problem",
                label: "Problem",
                children: (
                  <Link to={`/problems/${result.problemId}`}>
                    {problemTitle}
                  </Link>
                ),
              },
              {
                key: "version",
                label: "Pinned version",
                children: result.problemVersion,
              },
              {
                key: "language",
                label: "Language",
                children: languageNames[result.language],
              },
              {
                key: "submitted",
                label: "Submitted",
                children: dateTime(result.submittedAt),
              },
              {
                key: "graded",
                label: "Graded",
                children: dateTime(result.gradedAt),
              },
            ]}
          />
          <p className="privacy-note">
            Only aggregate results are shown. Hidden test inputs, outputs and
            identifiers stay private.
          </p>
        </section>
        <section className="panel source-panel">
          <div className="section-heading">
            <h2>Your submitted code</h2>
            <Button onClick={() => setShowSource(!showSource)}>
              {showSource ? "Hide code" : "View my code"}
            </Button>
          </div>
          {!showSource ? (
            <EmptyPanel description="Your source is loaded only when you ask to view it." />
          ) : source.isPending ? (
            <LoadingCard />
          ) : source.isError ? (
            <ErrorPanel
              error={source.error}
              retry={() => void source.refetch()}
            />
          ) : source.data?.sourceCode !== undefined ? (
            <Suspense fallback={<LoadingCard />}>
              <CodeEditor
                value={source.data.sourceCode}
                readOnly
                language={result.language}
                pathKey={`submission:${user?.id}:${result.id}`}
              />
            </Suspense>
          ) : (
            <EmptyPanel description="Source was not included in the server response." />
          )}
        </section>
      </div>
      <div className="mt-5">
        <Link to="/submissions">
          <Button>All submissions</Button>
        </Link>
      </div>
    </>
  );
}
