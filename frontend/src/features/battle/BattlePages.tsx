import { lazy, Suspense, useEffect, useState } from "react";
import { Alert, Avatar, Button, Input, Select, Table, Tag } from "antd";
import {
  ThunderboltOutlined,
  TeamOutlined,
  TrophyOutlined,
  ClockCircleOutlined,
} from "@ant-design/icons";
import { Link, useNavigate, useParams } from "react-router-dom";
import { env } from "../../lib/env";
import {
  ComingSoon,
  DemoNotice,
  DifficultyTag,
  LoadingCard,
  PageHeading,
} from "../../components/Common";
import { languageOptions } from "../../lib/presentation";
import { demoBattles, demoTemplates } from "../../mocks/future";
import type { Language } from "../../lib/types";
const CodeEditor = lazy(() => import("../../components/CodeEditor"));
export function BattleLobbyPage() {
  const [room, setRoom] = useState("");
  const navigate = useNavigate();
  if (!env.demoFeatures)
    return (
      <ComingSoon
        title="A good challenge deserves good company"
        phase="Battle and matchmaking"
      />
    );
  return (
    <>
      <PageHeading
        title="Better, together."
        subtitle="A little friendly competition. A fresh way to think."
      />
      <DemoNotice>
        Battle services are not connected. Matchmaking, ratings, room controls
        and results below are illustrative only.
      </DemoNotice>
      <div className="battle-stat-grid">
        <div className="stat-card">
          <span>Sample rating</span>
          <strong>1,428</strong>
          <Tag>Demo player</Tag>
        </div>
        <div className="stat-card">
          <span>Sample battles</span>
          <strong>14</strong>
        </div>
        <div className="stat-card">
          <span>Sample record</span>
          <strong>8 wins</strong>
        </div>
      </div>
      <div className="battle-choice-grid">
        <section className="panel battle-choice quick-match">
          <div className="stat-icon purple">
            <ThunderboltOutlined />
          </div>
          <h2>
            A fresh opponent.
            <br />A shared challenge.
          </h2>
          <p>Preview a 1v1 match with a coder at a similar sample rating.</p>
          <Button
            type="primary"
            size="large"
            onClick={() => navigate("/battle/matchmaking")}
          >
            Find demo opponent
          </Button>
        </section>
        <section className="panel battle-choice">
          <div className="stat-icon amber">
            <TeamOutlined />
          </div>
          <h2>
            Good company.
            <br />
            Great practice.
          </h2>
          <p>
            Explore the private-room interface without creating a real room.
          </p>
          <Input
            aria-label="Demo room code"
            placeholder="Enter a demo room code"
            value={room}
            onChange={(event) => setRoom(event.target.value)}
            maxLength={24}
          />
          <div className="flex gap-3 mt-3">
            <Button
              disabled={!room.trim()}
              onClick={() => navigate("/battle/matchmaking?room=demo")}
            >
              Join demo room
            </Button>
            <Button onClick={() => navigate("/battle/matchmaking?room=demo")}>
              Create demo room
            </Button>
          </div>
        </section>
      </div>
      <section className="panel">
        <div className="section-heading">
          <h2>
            Recent battles <Tag color="gold">DEMO</Tag>
          </h2>
        </div>
        <Table
          rowKey="id"
          dataSource={demoBattles}
          pagination={false}
          columns={[
            { title: "Opponent", dataIndex: "opponent" },
            {
              title: "Result",
              dataIndex: "result",
              render: (value) => (
                <Tag color={value === "Win" ? "green" : "red"}>{value}</Tag>
              ),
            },
            {
              title: "Illustrative rating change",
              dataIndex: "delta",
              render: (value) => (
                <span className={value > 0 ? "positive" : "negative"}>
                  {value > 0 ? "+" : ""}
                  {value}
                </span>
              ),
            },
            {
              title: "",
              render: () => (
                <Link to="/battle/sample/result">View demo result</Link>
              ),
            },
          ]}
        />
      </section>
    </>
  );
}
export function MatchmakingPage() {
  const [elapsed, setElapsed] = useState(0);
  useEffect(() => {
    const start = Date.now();
    const timer = setInterval(
      () => setElapsed(Math.floor((Date.now() - start) / 1000)),
      1000,
    );
    return () => clearInterval(timer);
  }, []);
  if (!env.demoFeatures)
    return (
      <ComingSoon
        title="Matchmaking is on its way"
        phase="Battle matchmaking"
      />
    );
  return (
    <>
      <PageHeading
        title="A new perspective awaits."
        subtitle="Preview a focused one-on-one challenge."
      />
      <DemoNotice>
        No queue was joined. The waiting state and match-found action are a
        local UI demonstration.
      </DemoNotice>
      <section className="panel matchmaking-card">
        <div className="matchmaking-orbit">
          <Avatar size={76} style={{ background: "#eeecff", color: "#635beb" }}>
            S
          </Avatar>
        </div>
        <Tag color="purple">QUICK MATCH · DEMO</Tag>
        <h2>Finding a little friendly competition…</h2>
        <p>Exploring the matchmaking experience with a sample player.</p>
        <strong className="queue-time">
          {String(Math.floor(elapsed / 60)).padStart(2, "0")}:
          {String(elapsed % 60).padStart(2, "0")}
        </strong>
        <div className="flex justify-center flex-wrap gap-3 mt-5">
          <Link to="/battle">
            <Button>Cancel preview</Button>
          </Link>
          <Link to="/battle/sample">
            <Button type="primary">Preview match found</Button>
          </Link>
        </div>
        <small>No real opponent will be connected.</small>
      </section>
    </>
  );
}
export function LiveBattlePage() {
  const { battleId } = useParams();
  const [language, setLanguage] = useState<Language>("PYTHON");
  const [code, setCode] = useState<Partial<Record<Language, string>>>({});
  const [endsAt] = useState(() => Date.now() + 15 * 60 * 1000);
  const [now, setNow] = useState(Date.now());
  const [reconnected, setReconnected] = useState(false);
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, []);
  if (!env.demoFeatures)
    return (
      <ComingSoon
        title="Live battles are not connected yet"
        phase="Battle sessions"
      />
    );
  const remaining = Math.max(0, Math.floor((endsAt - now) / 1000));
  return (
    <>
      <PageHeading
        title="One problem. Two perspectives."
        subtitle={`Sample battle ${battleId} · Only your editor is visible.`}
        extra={
          <Button onClick={() => setReconnected(true)}>
            Preview reconnect
          </Button>
        }
      />
      <DemoNotice>
        This is a local sample battle. The timer displays a demo snapshot
        deadline; no real match, submission, winner or rating is created.
      </DemoNotice>
      {reconnected && (
        <Alert
          className="mb-4"
          type="info"
          title="Demo snapshot reloaded"
          description="A future adapter must re-fetch authoritative state and ignore stale revisions. No live socket is connected."
        />
      )}
      <div className="battle-scoreboard">
        <div className="battle-player">
          <Avatar size={44}>S</Avatar>
          <div>
            <strong>Sample coder · You</strong>
            <span>1,428 · Solving</span>
          </div>
        </div>
        <div className="battle-clock">
          <small>
            <ClockCircleOutlined />
            TIME REMAINING · DEMO
          </small>
          <strong>
            {String(Math.floor(remaining / 60)).padStart(2, "0")}:
            {String(remaining % 60).padStart(2, "0")}
          </strong>
        </div>
        <div className="battle-player opponent">
          <div>
            <strong>CodePanda</strong>
            <span>1,410 · Solving</span>
          </div>
          <Avatar size={44} style={{ background: "#eaf3fb", color: "#547fba" }}>
            P
          </Avatar>
        </div>
      </div>
      <div className="workspace-grid">
        <section className="panel">
          <h2>Sum Two Integers</h2>
          <DifficultyTag value="EASY" />
          <p className="plain-content mt-5">
            Read two integers from standard input and print their sum. This
            original exercise demonstrates the workspace interface.
          </p>
          <h3>Public example</h3>
          <div className="example-card">
            <label>Input</label>
            <pre>2 3</pre>
            <label>Expected output</label>
            <pre>5</pre>
          </div>
          <p className="privacy-note">
            Opponent status: Solving. Opponent source code stays private.
          </p>
        </section>
        <section className="panel editor-panel">
          <div className="editor-toolbar">
            <strong>Your code only</strong>
            <Select
              aria-label="Demo battle language"
              value={language}
              options={languageOptions}
              onChange={setLanguage}
            />
          </div>
          <Suspense fallback={<LoadingCard />}>
            <CodeEditor
              value={code[language] ?? demoTemplates[language]}
              onChange={(value) =>
                setCode((previous) => ({ ...previous, [language]: value }))
              }
              language={language}
              pathKey={`demo-battle:${battleId}:${language}`}
            />
          </Suspense>
          <div className="editor-actions">
            <span className="muted">No execution is performed.</span>
            <Link to={`/battle/${battleId}/result`}>
              <Button type="primary">Preview demo result</Button>
            </Link>
          </div>
        </section>
      </div>
    </>
  );
}
export function BattleResultPage() {
  if (!env.demoFeatures)
    return (
      <ComingSoon
        title="Battle results are coming soon"
        phase="Official battle results"
      />
    );
  return (
    <>
      <PageHeading
        title="Every challenge leaves you better."
        subtitle="A preview of the post-battle experience."
      />
      <DemoNotice>
        No real battle was played. This outcome and both rating changes are
        fixed illustrative values, not a client-side Elo calculation.
      </DemoNotice>
      <section className="panel battle-result-card">
        <div className="result-trophy">
          <TrophyOutlined />
        </div>
        <Tag color="gold">DEMO OUTCOME</Tag>
        <h2>A good win. A great next step.</h2>
        <p>Sum Two Integers · Sample battle</p>
        <div className="battle-result-players">
          <div>
            <Avatar
              size={64}
              style={{ background: "#eeecff", color: "#635beb" }}
            >
              S
            </Avatar>
            <h3>Sample coder · You</h3>
            <Tag color="green">Accepted · demo</Tag>
            <strong>
              1,444 <em>+16</em>
            </strong>
          </div>
          <span className="versus">VS</span>
          <div>
            <Avatar size={64}>P</Avatar>
            <h3>CodePanda</h3>
            <Tag>Not accepted · demo</Tag>
            <strong>
              1,394 <em className="negative">−16</em>
            </strong>
          </div>
        </div>
        <div className="flex flex-wrap justify-center gap-3">
          <Link to="/battle">
            <Button type="primary">Back to battles</Button>
          </Link>
          <Link to="/leaderboard">
            <Button>View demo leaderboard</Button>
          </Link>
        </div>
      </section>
    </>
  );
}
