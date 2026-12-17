import { useState } from "react";
import { Table } from "antd";
import { useQuery } from "@tanstack/react-query";
import { ErrorPanel, PageHeading } from "../../components/Common";
import { api } from "../../lib/api";
import type { LeaderboardEntry } from "../../lib/types";
import { useAuth } from "../auth/useAuth";

const PAGE_SIZE = 20;

export function LeaderboardPage() {
  const { user } = useAuth();
  const [page, setPage] = useState(0);
  const ranking = useQuery({
    queryKey: ["private", user?.id, "my-ranking"],
    queryFn: ({ signal }) => api.myRanking(signal),
    refetchOnMount: "always",
  });
  const leaderboard = useQuery({
    queryKey: ["private", user?.id, "leaderboard", page],
    queryFn: ({ signal }) => api.leaderboard(page, PAGE_SIZE, signal),
    refetchOnMount: "always",
  });

  return (
    <>
      <PageHeading
        title="Leaderboard"
        subtitle="Global Elo rankings from rated battles."
      />
      {ranking.isError ? (
        <ErrorPanel
          error={ranking.error}
          retry={() => void ranking.refetch()}
          title="Your rank is unavailable"
        />
      ) : (
        ranking.data && (
          <p>
            {ranking.data.ranked ? (
              <>
                Your rank <strong>#{ranking.data.rank}</strong> ·{" "}
                {ranking.data.rating?.toLocaleString()} Elo
              </>
            ) : (
              "Your account is unranked. Finish a rated battle to enter the standings."
            )}
          </p>
        )
      )}
      <section className="panel">
        {leaderboard.isError ? (
          <ErrorPanel
            error={leaderboard.error}
            retry={() => void leaderboard.refetch()}
          />
        ) : (
          <Table<LeaderboardEntry>
            rowKey="userId"
            dataSource={leaderboard.data?.items}
            loading={leaderboard.isPending}
            scroll={{ x: 440 }}
            locale={{ emptyText: "No ranked players yet." }}
            pagination={{
              current: page + 1,
              pageSize: PAGE_SIZE,
              showSizeChanger: false,
              total: leaderboard.data?.totalElements,
              onChange: (nextPage) => setPage(nextPage - 1),
            }}
            columns={[
              {
                title: "Rank",
                dataIndex: "rank",
                width: 90,
                render: (rank: number) => <strong>#{rank}</strong>,
              },
              {
                title: "Player",
                render: (_, player) => (
                  <>
                    <strong>{player.displayName || player.username}</strong>{" "}
                    <span>@{player.username}</span>
                  </>
                ),
              },
              {
                title: "Elo",
                dataIndex: "rating",
                render: (rating: number) => rating.toLocaleString(),
              },
            ]}
          />
        )}
      </section>
    </>
  );
}
