import { useEffect, useState } from "react";
import { Alert, Button, Tag } from "antd";
import { ReloadOutlined } from "@ant-design/icons";
import { Link } from "react-router-dom";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  DifficultyTag,
  EmptyPanel,
  ErrorPanel,
  LoadingCard,
  PageHeading,
} from "../../components/Common";
import { api } from "../../lib/api";
import { dateTime, titleCase } from "../../lib/presentation";
import type { RecommendationStatus } from "../../lib/types";
import { useAuth } from "../auth/useAuth";

function isRunning(status?: RecommendationStatus | "EMPTY") {
  return status === "PENDING" || status === "RUNNING";
}

export function RecommendationsPage() {
  const { user } = useAuth();
  const client = useQueryClient();
  const [requestedRunId, setRequestedRunId] = useState<string>();
  const suggestions = useQuery({
    queryKey: ["private", user?.id, "recommendations"],
    queryFn: ({ signal }) => api.recommendations(signal),
    refetchOnMount: "always",
  });
  const skills = useQuery({
    queryKey: ["private", user?.id, "skill-profile"],
    queryFn: ({ signal }) => api.skillProfile(signal),
    refetchOnMount: "always",
  });
  const snapshot = suggestions.data;
  const runId =
    requestedRunId ??
    (isRunning(snapshot?.status) ? snapshot?.runId : undefined);
  const run = useQuery({
    queryKey: ["private", user?.id, "recommendation-run", runId],
    queryFn: ({ signal }) => api.recommendationRun(runId!, signal),
    enabled: Boolean(runId),
    refetchInterval: ({ state }) =>
      isRunning(state.data?.status) ? 1500 : false,
  });
  const refresh = useMutation({
    mutationFn: api.refreshRecommendations,
    onSuccess: (next) => {
      client.setQueryData(
        ["private", user?.id, "recommendation-run", next.runId],
        next,
      );
      setRequestedRunId(next.runId);
    },
  });

  const runStatus = run.data?.status;
  useEffect(() => {
    if (runStatus && !isRunning(runStatus)) {
      void client.invalidateQueries({
        queryKey: ["private", user?.id, "recommendations"],
      });
    }
  }, [client, runStatus, user?.id]);

  const waiting =
    refresh.isPending ||
    (Boolean(runId) && (run.isPending || isRunning(runStatus)));
  const labels = new Map(
    skills.data?.groups.flatMap((group) =>
      group.skills.map((skill) => [skill.skillId, skill.label] as const),
    ),
  );

  return (
    <>
      <PageHeading
        title="AI Practice"
        subtitle="Practice recommendations based on your submissions and skill profile."
        extra={
          <Button
            type="primary"
            icon={<ReloadOutlined />}
            loading={waiting}
            onClick={() => refresh.mutate()}
          >
            Refresh recommendations
          </Button>
        }
      />
      {refresh.isError && (
        <ErrorPanel
          error={refresh.error}
          title="Could not refresh recommendations"
        />
      )}
      {run.isError && (
        <ErrorPanel
          error={run.error}
          retry={() => void run.refetch()}
          title="Could not check the refresh"
        />
      )}
      {waiting && (
        <Alert type="info" title="Generating recommendations…" showIcon />
      )}
      {runStatus === "FAILED" && (
        <Alert
          type="error"
          title="The recommendation run failed. You can try refreshing again."
          showIcon
        />
      )}
      {(runStatus === "STALE" || snapshot?.stale) && !waiting && (
        <Alert
          type="warning"
          title="These recommendations may be out of date. Refresh to update them."
          showIcon
        />
      )}
      <section className="panel mt-4">
        <div className="section-heading">
          <div>
            <h2>Recommended problems</h2>
            {snapshot?.generatedAt && (
              <p>Updated {dateTime(snapshot.generatedAt)}</p>
            )}
          </div>
          {snapshot?.source && (
            <Tag>
              {snapshot.source === "AI_RERANKED" ? "AI ranked" : "Rule based"}
            </Tag>
          )}
        </div>
        {suggestions.isPending ? (
          <LoadingCard />
        ) : suggestions.isError ? (
          <ErrorPanel
            error={suggestions.error}
            retry={() => void suggestions.refetch()}
          />
        ) : snapshot?.items.length ? (
          <div className="recommendations-grid">
            {snapshot.items.map((item) => (
              <article className="recommendation-card" key={item.problemId}>
                <DifficultyTag value={item.difficulty} />
                <h3>{item.title}</h3>
                <Tag>
                  {labels.get(item.skillId) ??
                    titleCase(item.skillId.replaceAll("-", "_"))}
                </Tag>
                <p>{item.reason}</p>
                <Link to={`/problems/${item.problemId}`}>Open problem</Link>
              </article>
            ))}
          </div>
        ) : (
          <EmptyPanel
            description={
              waiting
                ? "Your recommendations will appear here."
                : "No recommendations yet. Select Refresh recommendations to generate a list."
            }
          />
        )}
      </section>
      <section className="panel mt-4">
        <h2>Your skill profile</h2>
        {skills.isPending ? (
          <LoadingCard />
        ) : skills.isError ? (
          <ErrorPanel
            error={skills.error}
            retry={() => void skills.refetch()}
          />
        ) : (
          <div className="skill-tier-grid">
            {skills.data.groups.map((group) => (
              <div className="skill-tier" key={group.tier}>
                <h3>{titleCase(group.tier)}</h3>
                <div className="skill-chip-list">
                  {group.skills.map((skill) => (
                    <div className="skill-count" key={skill.skillId}>
                      <span>{skill.label}</span>
                      <strong>
                        {skill.solvedCount}/{skill.attemptedCount} solved
                      </strong>
                    </div>
                  ))}
                </div>
              </div>
            ))}
          </div>
        )}
      </section>
    </>
  );
}
