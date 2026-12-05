import { useEffect, useRef, useState } from "react";
import { Alert, Button, Tag } from "antd";
import {
  BulbOutlined,
  ReloadOutlined,
  RocketOutlined,
} from "@ant-design/icons";
import { Link } from "react-router-dom";
import { env } from "../../lib/env";
import {
  ComingSoon,
  DemoNotice,
  DifficultyTag,
  PageHeading,
} from "../../components/Common";

import { demoRecommendations } from "../../mocks/future";
import { DemoSkillsPanel } from "./SkillsPanel";
export function RecommendationsPage() {
  const [refreshing, setRefreshing] = useState(false);
  const [refreshed, setRefreshed] = useState(false);
  const [fallback, setFallback] = useState(false);
  const timer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  useEffect(() => () => clearTimeout(timer.current), []);
  if (!env.demoFeatures)
    return (
      <ComingSoon
        title="A more personal way to practice"
        phase="AI recommendations and skill analytics"
      />
    );
  const refresh = () => {
    setRefreshing(true);
    timer.current = setTimeout(() => {
      setRefreshing(false);
      setRefreshed(true);
    }, 700);
  };
  return (
    <>
      <PageHeading
        title="A little direction. A lot of progress."
        subtitle="Explore what a more focused practice session could look like."
        extra={
          <Button
            icon={<ReloadOutlined />}
            loading={refreshing}
            onClick={refresh}
          >
            Refresh preview
          </Button>
        }
      />
      <DemoNotice>
        AI Practice is a design preview. No recommendation service or external
        AI is called, and none of these suggestions reflect your account.
      </DemoNotice>
      <section className="focus-card">
        <div className="stat-icon purple">
          <BulbOutlined />
        </div>
        <div>
          <span className="eyebrow">ILLUSTRATIVE PRACTICE FOCUS</span>
          <h2>Turn small patterns into stronger instincts.</h2>
          <p>
            A balanced mix of fundamentals and a gentle challenge. Start
            wherever curiosity takes you.
          </p>
        </div>
        <RocketOutlined className="focus-art" aria-hidden="true" />
      </section>
      {refreshed && (
        <Alert
          className="mb-4"
          type="info"
          title="Preview refreshed. No real recommendation run was created."
        />
      )}
      {fallback && (
        <Alert
          className="mb-4"
          type="warning"
          title="Demo fallback state"
          description="The previous suggestions remain visible. A future service could return a rule-based snapshot when AI is unavailable."
        />
      )}
      <section className="panel">
        <div className="section-heading">
          <h2>
            For your next session <Tag color="gold">DEMO</Tag>
          </h2>
          <Button type="text" onClick={() => setFallback(!fallback)}>
            {fallback ? "Show ready state" : "Preview fallback state"}
          </Button>
        </div>
        <div
          className={
            refreshing
              ? "recommendations-grid refreshing"
              : "recommendations-grid"
          }
          aria-busy={refreshing}
        >
          {demoRecommendations.map((item, index) => (
            <article className="recommendation-card" key={item.id}>
              <div className="flex justify-between items-center">
                <span className="recommendation-number">0{index + 1}</span>
                <DifficultyTag value={item.difficulty} />
              </div>
              <h3>{item.title}</h3>
              <Tag>{item.skill}</Tag>
              <p>{item.reason}</p>
              <Link to={`/demo/problems/${item.id}`}>
                <Button block>Try demo workspace</Button>
              </Link>
            </article>
          ))}
        </div>
      </section>
      <DemoSkillsPanel />
    </>
  );
}
