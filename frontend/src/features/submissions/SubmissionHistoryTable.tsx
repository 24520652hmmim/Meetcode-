import { useState } from "react";
import { Button, Table, Tag } from "antd";
import { useQuery } from "@tanstack/react-query";
import { Link } from "react-router-dom";
import {
  EmptyPanel,
  ErrorPanel,
  LoadingCard,
  StatusTag,
} from "../../components/Common";
import { api } from "../../lib/api";
import { dateTime, languageNames } from "../../lib/presentation";
import type { SubmissionHistory } from "../../lib/types";
import { useAuth } from "../auth/useAuth";
import { useProblemTitle } from "./useProblemTitle";

const PAGE_SIZE = 20;

function ProblemLink({ problemId }: { problemId: string }) {
  const title = useProblemTitle(problemId);
  if (title.isPending) return <span>Loading problem…</span>;
  if (!title.data) return <span>Problem unavailable</span>;
  return <Link to={`/problems/${problemId}`}>{title.data}</Link>;
}

export function SubmissionHistoryTable({
  page,
  problemId,
  language,
  status,
  problemTitle,
  onPageChange,
}: {
  page: number;
  problemId?: string;
  language?: string;
  status?: string;
  problemTitle?: string;
  onPageChange: (page: number) => void;
}) {
  const { ready, user } = useAuth();
  const filters = { page, size: PAGE_SIZE, problemId, language, status };
  const query = useQuery({
    queryKey: ["private", user?.id, "history", filters],
    queryFn: ({ signal }) => api.history(filters, signal),
    enabled: Boolean(user),
    refetchOnMount: "always",
  });

  if (!ready) return <LoadingCard />;
  if (!user)
    return (
      <EmptyPanel
        description="Sign in to see your submissions for this problem."
        action={
          <Link to="/signin" state={{ from: `/problems/${problemId}` }}>
            <Button type="primary">Sign in</Button>
          </Link>
        }
      />
    );
  if (query.isError)
    return (
      <ErrorPanel error={query.error} retry={() => void query.refetch()} />
    );

  return (
    <Table<SubmissionHistory>
      rowKey="id"
      loading={query.isPending}
      dataSource={query.data?.items}
      scroll={{ x: problemTitle ? 620 : 760 }}
      size={problemTitle ? "small" : "large"}
      locale={{
        emptyText: problemTitle
          ? "You haven’t submitted a solution for this problem yet."
          : "No submissions match your current filters.",
      }}
      pagination={{
        current: page + 1,
        pageSize: PAGE_SIZE,
        total: query.data?.totalElements,
        showSizeChanger: false,
        onChange: (nextPage) => onPageChange(nextPage - 1),
      }}
      columns={[
        {
          title: "Submitted by",
          key: "submittedBy",
          render: () => user.displayName || user.username,
        },
        {
          title: "Problem",
          key: "problem",
          render: (_, row) => (
            <span className="inline-flex flex-wrap items-center gap-1">
              {problemTitle || <ProblemLink problemId={row.problemId} />}
              <Tag>v{row.problemVersion}</Tag>
            </span>
          ),
        },
        {
          title: "Language",
          key: "language",
          render: (_, row) => languageNames[row.language] || row.language,
        },
        {
          title: "Status",
          key: "status",
          render: (_, row) => <StatusTag value={row.status} />,
        },
        {
          title: "Submitted",
          key: "submittedAt",
          render: (_, row) => dateTime(row.submittedAt),
        },
        {
          title: "Result",
          key: "result",
          render: (_, row) => (
            <Link to={`/submissions/${row.id}`}>View result</Link>
          ),
        },
      ]}
    />
  );
}

export function ProblemSubmissionHistory({
  problemId,
  title,
}: {
  problemId: string;
  title: string;
}) {
  const [page, setPage] = useState(0);
  return (
    <SubmissionHistoryTable
      page={page}
      problemId={problemId}
      problemTitle={title}
      onPageChange={setPage}
    />
  );
}
