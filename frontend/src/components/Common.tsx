import { Alert, Button, Empty, Result, Skeleton, Tag, Typography } from "antd";
import { Link } from "react-router-dom";
import { normalizeError } from "../lib/errors";
import type { ReactNode } from "react";
import type { Difficulty } from "../lib/types";
import { isPending, isTerminal, titleCase, shortId } from "../lib/presentation";
export function DifficultyTag({ value }: { value: Difficulty }) {
  return (
    <Tag className={`difficulty-tag ${value.toLowerCase()}`}>
      {titleCase(value)}
    </Tag>
  );
}
export function StatusTag({ value }: { value: string }) {
  return (
    <Tag
      className="status-tag"
      color={
        value === "ACCEPTED"
          ? "green"
          : isPending(value)
            ? "gold"
            : isTerminal(value)
              ? "red"
              : "default"
      }
    >
      {titleCase(value)}
    </Tag>
  );
}
export function PageHeading({
  title,
  subtitle,
  extra,
}: {
  title: string;
  subtitle: string;
  extra?: ReactNode;
}) {
  return (
    <div className="page-heading">
      <div>
        <h1>{title}</h1>
        <p>{subtitle}</p>
      </div>
      {extra && <div className="heading-actions">{extra}</div>}
    </div>
  );
}
export function ErrorPanel({
  error,
  retry,
  title = "Unable to load this section",
}: {
  error: unknown;
  retry?: () => void;
  title?: string;
}) {
  const failure = normalizeError(error);
  return (
    <Alert
      type="error"
      showIcon
      title={title}
      description={
        <>
          <p>{failure.message}</p>
          {failure.retryAfter && (
            <p>Try again in {failure.retryAfter} seconds.</p>
          )}
          {failure.requestId && (
            <Typography.Text type="secondary">
              Request {shortId(failure.requestId)}
            </Typography.Text>
          )}
          {retry && (
            <div className="mt-3">
              <Button onClick={retry}>Try again</Button>
            </div>
          )}
        </>
      }
    />
  );
}
export function LoadingCard() {
  return (
    <div className="panel" role="status" aria-label="Loading content">
      <Skeleton active paragraph={{ rows: 4 }} />
    </div>
  );
}
export function EmptyPanel({
  description = "Nothing here yet.",
  action,
}: {
  description?: string;
  action?: ReactNode;
}) {
  return (
    <div className="empty-panel">
      <Empty description={description} image={Empty.PRESENTED_IMAGE_SIMPLE}>
        {action}
      </Empty>
    </div>
  );
}
export function DemoNotice({ children }: { children?: ReactNode }) {
  return (
    <Alert
      className="demo-notice"
      type="warning"
      showIcon
      title={
        <>
          <Tag color="gold">DEMO</Tag>Illustrative preview
        </>
      }
      description={
        children ||
        "These sample values are separate from your account. This feature is not connected to a live backend."
      }
    />
  );
}
export function ComingSoon({ title, phase }: { title: string; phase: string }) {
  return (
    <Result
      icon={<span className="feature-icon">⌘</span>}
      title={title}
      subTitle={`${phase} is not connected yet. No real request or result is simulated.`}
      extra={
        <Link to="/problems">
          <Button type="primary">Browse problems</Button>
        </Link>
      }
    />
  );
}
