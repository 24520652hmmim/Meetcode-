import { Button, Tag } from "antd";
import {
  CodeOutlined,
  ThunderboltOutlined,
  TrophyOutlined,
  HistoryOutlined,
  RocketOutlined,
} from "@ant-design/icons";
import { Link } from "react-router-dom";
import { useQuery } from "@tanstack/react-query";
import { useAuth } from "../auth/useAuth";
import { api } from "../../lib/api";
import {
  DifficultyTag,
  EmptyPanel,
  ErrorPanel,
  LoadingCard,
  StatusTag,
} from "../../components/Common";
import { shortId } from "../../lib/presentation";
export function HomePage() {
  const { user } = useAuth();
  const catalog = useQuery({
    queryKey: ["public", "home-catalog"],
    queryFn: ({ signal }) =>
      api.problems({ page: 0, size: 4, sort: "publishedAt,desc" }, signal),
  });
  const history = useQuery({
    queryKey: ["private", user?.id, "home-history"],
    queryFn: ({ signal }) => api.history({ page: 0, size: 4 }, signal),
    enabled: !!user,
  });
  return (
    <>
      <div className="home-hero">
        <div className="hero-copy">
          <span className="eyebrow">ONE PROBLEM AT A TIME</span>
          <h1>
            {user ? (
              <>
                Welcome back, <em>{user.displayName}.</em>
              </>
            ) : (
              <>
                A little practice.
                <br />
                <em>A lot of possibility.</em>
              </>
            )}
          </h1>
          <p>
            A focused place to sharpen your thinking, solve something new,
            <br className="desktop-break" /> and grow into the coder you want to
            be.
          </p>
          <div className="flex flex-wrap gap-3">
            <Link to="/problems">
              <Button type="primary" size="large" icon={<CodeOutlined />}>
                Solve problems
              </Button>
            </Link>
            <Link to="/battle">
              <Button size="large" icon={<ThunderboltOutlined />}>
                Explore battles
              </Button>
            </Link>
          </div>
        </div>
        <div className="hero-art" aria-hidden="true">
          <div className="art-spark spark-one">+</div>
          <div className="art-spark spark-two">✦</div>
          <div className="art-window">
            <div className="window-dots">
              <i />
              <i />
              <i />
            </div>
            <div className="art-code">{"</>"}</div>
            <div className="art-line" />
            <div className="art-line short" />
          </div>
          <div className="art-trophy">
            <TrophyOutlined />
          </div>
          <div className="art-base" />
        </div>
      </div>
      <div className="stats-grid">
        <div className="stat-card">
          <span className="stat-icon purple">
            <CodeOutlined />
          </span>
          <div>
            <strong>{catalog.data?.totalElements ?? "—"}</strong>
            <span>Published problems</span>
          </div>
        </div>
        <div className="stat-card">
          <span className="stat-icon amber">
            <HistoryOutlined />
          </span>
          <div>
            <strong>{user ? (history.data?.totalElements ?? "—") : "—"}</strong>
            <span>
              {user ? "Your submissions" : "Sign in to track submissions"}
            </span>
          </div>
        </div>
        <div className="stat-card">
          <span className="stat-icon green">
            <TrophyOutlined />
          </span>
          <div>
            <strong>{user?.rating ?? "—"}</strong>
            <span>
              {user ? "Your current rating" : "Your journey starts here"}
            </span>
          </div>
        </div>
      </div>
      <div className="home-grid">
        <section className="panel">
          <div className="section-heading">
            <h2>Find your next challenge</h2>
            <Link to="/problems">Browse all</Link>
          </div>
          {catalog.isPending ? (
            <LoadingCard />
          ) : catalog.isError ? (
            <ErrorPanel
              error={catalog.error}
              retry={() => void catalog.refetch()}
              title="Catalog not available"
            />
          ) : catalog.data.items.length === 0 ? (
            <EmptyPanel description="No published problems yet." />
          ) : (
            catalog.data.items.map((problem) => (
              <Link
                className="problem-mini"
                to={`/problems/${problem.id}`}
                key={problem.id}
              >
                <span className="mini-code">
                  <CodeOutlined />
                </span>
                <div>
                  <strong>{problem.title}</strong>
                  <small>{problem.skillIds.join(" · ")}</small>
                </div>
                <DifficultyTag value={problem.difficulty} />
              </Link>
            ))
          )}
        </section>
        <section className="panel">
          <div className="section-heading">
            <h2>Recent submissions</h2>
            {user && <Link to="/submissions">View history</Link>}
          </div>
          {!user ? (
            <EmptyPanel
              description="Your progress deserves a home. Sign in to keep track."
              action={
                <Link to="/signin">
                  <Button>Sign in</Button>
                </Link>
              }
            />
          ) : history.isPending ? (
            <LoadingCard />
          ) : history.isError ? (
            <ErrorPanel
              error={history.error}
              retry={() => void history.refetch()}
            />
          ) : !history.data?.items.length ? (
            <EmptyPanel description="Your first submission is a good place to start." />
          ) : (
            history.data.items.map((item) => (
              <Link
                className="submission-mini"
                to={`/submissions/${item.id}`}
                key={item.id}
              >
                <div>
                  <strong>Problem {shortId(item.problemId)}</strong>
                  <small>{item.language}</small>
                </div>
                <StatusTag value={item.status} />
              </Link>
            ))
          )}
        </section>
        <section className="practice-promo">
          <span className="stat-icon purple">
            <RocketOutlined />
          </span>
          <div>
            <Tag color="purple">A DIFFERENT WAY TO PRACTICE</Tag>
            <h2>Build skills, one good challenge at a time.</h2>
            <p>
              Explore the AI Practice preview and see how focused
              recommendations could support your next step.
            </p>
          </div>
          <Link to="/recommendations">
            <Button>Explore AI Practice</Button>
          </Link>
        </section>
      </div>
    </>
  );
}
