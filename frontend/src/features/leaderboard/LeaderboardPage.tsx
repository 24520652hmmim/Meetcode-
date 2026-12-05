import { useState } from "react";
import { Avatar, Input, Table, Tag } from "antd";
import { TrophyOutlined } from "@ant-design/icons";
import { env } from "../../lib/env";
import { ComingSoon, DemoNotice, PageHeading } from "../../components/Common";

import { demoLeaderboard } from "../../mocks/future";
export function LeaderboardPage() {
  const [search, setSearch] = useState("");
  if (!env.demoFeatures)
    return (
      <ComingSoon
        title="A shared sense of progress"
        phase="The global leaderboard"
      />
    );
  const players = demoLeaderboard.filter((player) =>
    player.username.toLowerCase().includes(search.toLowerCase()),
  );
  return (
    <>
      <PageHeading
        title="A little friendly inspiration."
        subtitle="Explore a preview of the MeetCode community leaderboard."
      />
      <DemoNotice>
        All ranks and ratings below are synthetic. No leaderboard endpoint is
        called, and this is not your account's ranking.
      </DemoNotice>
      <div className="podium-grid">
        {demoLeaderboard.slice(0, 3).map((player) => (
          <div
            className={`panel podium-card place-${player.rank}`}
            key={player.rank}
          >
            <span className="podium-rank">
              <TrophyOutlined />#{player.rank}
            </span>
            <Avatar
              size={56}
              style={{ background: "#eeecff", color: "#635beb" }}
            >
              {player.username[0]}
            </Avatar>
            <h2>{player.username}</h2>
            <strong>{player.rating.toLocaleString()}</strong>
            <small>Sample rating</small>
          </div>
        ))}
      </div>
      <section className="panel">
        <div className="section-heading">
          <h2>
            Community preview <Tag color="gold">DEMO</Tag>
          </h2>
          <Input.Search
            aria-label="Search demo players"
            placeholder="Find a sample player"
            value={search}
            onChange={(event) => setSearch(event.target.value)}
            style={{ maxWidth: 260 }}
          />
        </div>
        <Table
          rowKey="rank"
          dataSource={players}
          scroll={{ x: 600 }}
          pagination={{ pageSize: 5, showSizeChanger: false }}
          columns={[
            {
              title: "Rank",
              dataIndex: "rank",
              width: 90,
              render: (rank) => <strong>#{rank}</strong>,
            },
            {
              title: "Coder",
              dataIndex: "username",
              render: (username) => (
                <span className="flex items-center gap-3">
                  <Avatar size={32}>{username[0]}</Avatar>
                  <strong>{username}</strong>
                </span>
              ),
            },
            { title: "Sample rating", dataIndex: "rating" },
            { title: "Sample battles", dataIndex: "battles" },
            { title: "Sample wins", dataIndex: "wins" },
          ]}
        />
      </section>
    </>
  );
}
