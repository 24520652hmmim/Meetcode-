import { lazy, Suspense, useEffect, useRef, useState } from "react";
import {
  Alert,
  Button,
  Input,
  Popconfirm,
  Select,
  Space,
  Table,
  Tag,
  Typography,
} from "antd";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import {
  Link,
  Navigate,
  useLocation,
  useNavigate,
  useParams,
} from "react-router-dom";
import {
  DifficultyTag,
  EmptyPanel,
  ErrorPanel,
  LoadingCard,
  PageHeading,
} from "../../components/Common";
import { api } from "../../lib/api";
import { env } from "../../lib/env";
import { dateTime, languageNames, titleCase } from "../../lib/presentation";
import type { BattleView, Language } from "../../lib/types";
import { useAuth } from "../auth/useAuth";
import { draftKey, draftStore } from "../problems/drafts";
import { PublicExamples } from "../problems/PublicExamples";

const CodeEditor = lazy(() => import("../../components/CodeEditor"));
const REFRESH_MS = 3000;
const invitationPattern = /^[A-Za-z0-9_-]{32}$/;

function isClosed(battle?: BattleView) {
  return battle?.state === "FINISHED" || battle?.state === "CANCELLED";
}

export function BattleLobbyPage() {
  const navigate = useNavigate();
  const { user } = useAuth();
  const [invitation, setInvitation] = useState("");
  const [page, setPage] = useState(0);
  const history = useQuery({
    queryKey: ["private", user?.id, "battles", page],
    queryFn: ({ signal }) => api.battles(page, signal),
    refetchOnMount: "always",
  });
  const create = useMutation({
    mutationFn: api.createBattleRoom,
    onSuccess: (room) =>
      navigate(`/battle/${room.battle.id}`, {
        state: { invitation: room.invitation },
      }),
  });
  const join = useMutation({
    mutationFn: api.joinBattleRoom,
    onSuccess: (battle) => navigate(`/battle/${battle.id}`),
  });

  const code = invitation.trim();
  const roomActionPending = create.isPending || join.isPending;
  const roomError = create.error || join.error;

  return (
    <>
      <PageHeading
        title="Battle"
        subtitle="Find an opponent by Elo or invite a friend to a private room."
      />
      <section className="panel">
        <div className="section-heading">
          <h2>Start a battle</h2>
          <Link to="/battle/matchmaking">
            <Button type="primary">Find an opponent</Button>
          </Link>
        </div>
        <Space wrap>
          <Input
            aria-label="Invitation code"
            placeholder="Invitation code"
            maxLength={32}
            value={invitation}
            onChange={(event) => setInvitation(event.target.value)}
            onPressEnter={() => {
              if (!roomActionPending && invitationPattern.test(code))
                join.mutate(code);
            }}
          />
          <Button
            disabled={roomActionPending || !invitationPattern.test(code)}
            loading={join.isPending}
            onClick={() => join.mutate(code)}
          >
            Join private room
          </Button>
          <Button
            disabled={roomActionPending}
            loading={create.isPending}
            onClick={() => create.mutate()}
          >
            Create private room
          </Button>
        </Space>
        {roomError && (
          <div className="mt-4">
            <ErrorPanel error={roomError} title="Could not open the room" />
          </div>
        )}
      </section>
      <section className="panel mt-4">
        <h2>Battle history</h2>
        {history.isError ? (
          <ErrorPanel
            error={history.error}
            retry={() => void history.refetch()}
          />
        ) : (
          <Table<BattleView>
            rowKey="id"
            loading={history.isPending}
            dataSource={history.data?.items}
            scroll={{ x: 500 }}
            locale={{ emptyText: "You have no battles yet." }}
            pagination={{
              current: page + 1,
              pageSize: 10,
              total: history.data?.totalElements,
              showSizeChanger: false,
              onChange: (next) => setPage(next - 1),
            }}
            columns={[
              { title: "Problem", render: (_, battle) => battle.problem.title },
              {
                title: "Status",
                render: (_, battle) => <Tag>{titleCase(battle.state)}</Tag>,
              },
              {
                title: "Created",
                render: (_, battle) => dateTime(battle.createdAt),
              },
              {
                title: "Battle",
                render: (_, battle) => (
                  <Link
                    to={`/battle/${battle.id}${isClosed(battle) ? "/result" : ""}`}
                  >
                    {isClosed(battle) ? "View result" : "Open battle"}
                  </Link>
                ),
              },
            ]}
          />
        )}
      </section>
    </>
  );
}

export function MatchmakingPage() {
  const { user } = useAuth();
  const client = useQueryClient();
  const queueKey = ["private", user?.id, "matchmaking"];
  const queue = useQuery({
    queryKey: queueKey,
    queryFn: ({ signal }) => api.matchmaking(signal),
    refetchInterval: ({ state }) =>
      state.status === "error" ? false : REFRESH_MS,
    refetchOnMount: "always",
  });
  const update = useMutation({
    mutationFn: (joining: boolean) =>
      joining ? api.joinMatchmaking() : api.leaveMatchmaking(),
    onMutate: () => client.cancelQueries({ queryKey: queueKey }),
    onSuccess: (data) => client.setQueryData(queueKey, data),
    onSettled: () => client.invalidateQueries({ queryKey: queueKey }),
  });
  if (queue.data?.state === "MATCHED" && queue.data.battleId)
    return <Navigate to={`/battle/${queue.data.battleId}`} replace />;

  return (
    <>
      <PageHeading
        title="Matchmaking"
        subtitle="The server matches players using their current Elo."
      />
      <section className="panel matchmaking-card">
        {queue.isPending ? (
          <LoadingCard />
        ) : queue.isError ? (
          <ErrorPanel error={queue.error} retry={() => void queue.refetch()} />
        ) : (
          <>
            <h2>
              {queue.data.state === "IDLE"
                ? "Ready to find an opponent?"
                : titleCase(queue.data.state)}
            </h2>
            {queue.data.state === "IDLE" ? (
              <Button
                type="primary"
                loading={update.isPending}
                onClick={() => update.mutate(true)}
              >
                Join queue
              </Button>
            ) : (
              <>
                <p>
                  {queue.data.state === "RESERVED"
                    ? "Preparing the battle…"
                    : "Waiting for a match…"}
                </p>
                {queue.data.state === "QUEUED" && (
                  <Button
                    loading={update.isPending}
                    onClick={() => update.mutate(false)}
                  >
                    Leave queue
                  </Button>
                )}
              </>
            )}
          </>
        )}
        {update.isError && <ErrorPanel error={update.error} />}
        <p>
          <Link to="/battle">Back to Battle</Link>
        </p>
      </section>
    </>
  );
}

function useBattle(id: string) {
  const { user } = useAuth();
  return useQuery({
    queryKey: ["private", user?.id, "battle", id],
    queryFn: ({ signal }) => api.battle(id, signal),
    enabled: Boolean(id),
    refetchOnMount: "always",
    refetchInterval: ({ state }) =>
      state.status === "error" || isClosed(state.data) ? false : REFRESH_MS,
  });
}

function PlayerName({ id }: { id: string }) {
  const { user } = useAuth();
  const profile = useQuery({
    queryKey: ["private", user?.id, "battle-player", id],
    queryFn: ({ signal }) => api.player(id, signal),
    enabled: id !== user?.id,
  });
  return (
    <>
      {id === user?.id
        ? user.displayName || user.username
        : profile.data?.displayName || profile.data?.username || "Opponent"}
    </>
  );
}

function BattleEditor({ battle, open }: { battle: BattleView; open: boolean }) {
  const [selected, setSelected] = useState<Language>();
  const attempt = useRef<
    { language: Language; code: string; key: string } | undefined
  >(undefined);
  const navigate = useNavigate();
  const client = useQueryClient();
  const { user } = useAuth();
  const [drafts, setDrafts] = useState<Partial<Record<Language, string>>>(() =>
    Object.fromEntries(
      battle.problem.languages.map((value) => [
        value,
        draftStore.get(
          draftKey(
            user?.id || "",
            `battle:${battle.id}`,
            battle.problem.version,
            value,
          ),
        ) ?? "",
      ]),
    ),
  );
  const language = selected ?? battle.problem.languages[0];
  const code = language ? (drafts[language] ?? "") : "";
  const submit = useMutation({
    mutationFn: () => {
      if (!language || !code.trim() || !open)
        throw new Error("Write a solution before submitting.");
      if (new TextEncoder().encode(code).length > 65536)
        throw new Error("Your solution exceeds 64 KiB.");
      if (
        attempt.current?.language !== language ||
        attempt.current.code !== code
      ) {
        attempt.current = { language, code, key: crypto.randomUUID() };
      }
      return api.submit(
        {
          battleId: battle.id,
          problemId: battle.problem.id,
          language,
          sourceCode: code,
        },
        attempt.current.key,
      );
    },
    onSuccess: (submission) => {
      void client.invalidateQueries({
        queryKey: ["private", user?.id, "history"],
      });
      navigate(`/submissions/${submission.submissionId}`, {
        state: {
          title: battle.problem.title,
          requestedVersion: battle.problem.version,
          battleId: battle.id,
        },
      });
    },
  });

  if (!language)
    return (
      <EmptyPanel description="No languages are enabled for this battle." />
    );
  return (
    <section className="panel editor-panel">
      <div className="editor-toolbar">
        <strong>Code editor</strong>
        <Select
          aria-label="Battle language"
          value={language}
          onChange={setSelected}
          options={battle.problem.languages.map((value) => ({
            value,
            label: languageNames[value],
          }))}
        />
      </div>
      <Suspense fallback={<LoadingCard />}>
        <CodeEditor
          language={language}
          value={code}
          onChange={(next) => {
            setDrafts((previous) => ({ ...previous, [language]: next }));
            draftStore.set(
              draftKey(
                user?.id || "",
                `battle:${battle.id}`,
                battle.problem.version,
                language,
              ),
              next,
            );
          }}
          readOnly={!open}
          pathKey={`battle:${battle.id}:${language}`}
        />
      </Suspense>
      <div className="editor-actions">
        <span>
          Read stdin and write stdout.
          {language === "JAVA" && " Use public class Main."}
        </span>
        <Button
          type="primary"
          loading={submit.isPending}
          disabled={!open || !code.trim() || env.submissionMode === "disabled"}
          onClick={() => submit.mutate()}
        >
          Submit solution
        </Button>
      </div>
      {submit.isError && (
        <ErrorPanel
          error={submit.error}
          title="Could not submit your solution"
        />
      )}
    </section>
  );
}

function BattleProblem({ problem }: { problem: BattleView["problem"] }) {
  const catalog = useQuery({
    queryKey: ["public", "problem", problem.id],
    queryFn: ({ signal }) => api.problem(problem.id, signal),
    enabled: problem.examples == null,
  });
  const matching =
    catalog.data?.version === problem.version ? catalog.data : undefined;
  const difficulty = problem.difficulty ?? matching?.difficulty;
  const examples = problem.examples ?? matching?.examples;
  const skillLabels =
    matching?.skills ??
    problem.skillIds?.map((id) => ({
      id,
      label: titleCase(id.replaceAll("-", "_")),
    }));

  return (
    <>
      <div className="flex flex-wrap items-center gap-3">
        <h2>{problem.title}</h2>
        {difficulty && <DifficultyTag value={difficulty} />}
      </div>
      <div className="problem-metadata">
        <span>{problem.timeLimitMs} ms</span>
        <span>{problem.memoryLimitMb} MiB</span>
        <span>Version {problem.version}</span>
      </div>
      {skillLabels?.length ? (
        <div className="skill-tags">
          {skillLabels.map(({ id, label }) => (
            <Tag key={id}>{label}</Tag>
          ))}
        </div>
      ) : null}
      <div className="statement-content">
        <h2>Description</h2>
        <p className="plain-content">{problem.statement}</p>
        {problem.constraints && (
          <>
            <h2>Constraints</h2>
            <p className="plain-content">{problem.constraints}</p>
          </>
        )}
        <h2>Public examples</h2>
        {examples ? (
          <PublicExamples examples={examples} />
        ) : catalog.isError ? (
          <ErrorPanel
            error={catalog.error}
            title="Could not load public examples"
            retry={() => void catalog.refetch()}
          />
        ) : catalog.isPending ? (
          <LoadingCard />
        ) : (
          <p>Public examples are unavailable for this battle's version.</p>
        )}
      </div>
    </>
  );
}

export function LiveBattlePage() {
  const { battleId = "" } = useParams();
  const location = useLocation();
  const query = useBattle(battleId);
  const client = useQueryClient();
  const { user } = useAuth();
  const [now, setNow] = useState(() => Date.now());
  const battleKey = ["private", user?.id, "battle", battleId];
  const finish = useMutation({
    mutationFn: () => api.cancelBattle(battleId),
    onMutate: () => client.cancelQueries({ queryKey: battleKey }),
    onSuccess: (battle) => {
      client.setQueryData(battleKey, battle);
      void client.invalidateQueries({
        queryKey: ["private", user?.id, "battles"],
      });
    },
  });

  const waiting = query.data?.state === "WAITING";
  const cutoff = waiting ? query.data?.expiresAt : query.data?.deadline;
  useEffect(() => {
    if (!cutoff || isClosed(query.data)) return;
    const interval = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(interval);
  }, [cutoff, query.data]);

  if (query.isPending) return <LoadingCard />;
  if (query.isError)
    return (
      <ErrorPanel error={query.error} retry={() => void query.refetch()} />
    );
  const battle = query.data;
  if (isClosed(battle))
    return <Navigate to={`/battle/${battleId}/result`} replace />;
  const invitation =
    typeof location.state?.invitation === "string"
      ? location.state.invitation
      : undefined;
  const remaining = cutoff
    ? Math.max(0, Math.ceil((Date.parse(cutoff) - now) / 1000))
    : 0;
  const open = battle.state === "ACTIVE" && remaining > 0;
  const clock = `${Math.floor(remaining / 60)}:${String(remaining % 60).padStart(2, "0")}`;

  return (
    <>
      <PageHeading
        title={battle.problem.title}
        subtitle={
          waiting
            ? `Waiting for an opponent · room expires in ${clock}`
            : open
              ? `Time left ${clock}`
              : "Waiting for final verdicts."
        }
        extra={
          (open || waiting) && (
            <Popconfirm
              title={waiting ? "Cancel the room?" : "Concede the battle?"}
              onConfirm={() => finish.mutate()}
            >
              <Button danger loading={finish.isPending}>
                {waiting ? "Cancel room" : "Concede"}
              </Button>
            </Popconfirm>
          )
        }
      />
      {finish.isError && <ErrorPanel error={finish.error} />}
      {waiting ? (
        <section className="panel">
          {invitation ? (
            <p>
              Invitation code{" "}
              <Typography.Text code copyable>
                {invitation}
              </Typography.Text>
            </p>
          ) : (
            <Alert
              type="info"
              title="Waiting for a player to join this room."
            />
          )}
          <Link to="/battle">Back to Battle</Link>
        </section>
      ) : (
        <div className="workspace-grid">
          <section className="panel problem-panel">
            <BattleProblem problem={battle.problem} />
            <h2>Players</h2>
            <ul>
              {battle.participantIds.map((id) => (
                <li key={id}>
                  <PlayerName id={id} />
                </li>
              ))}
            </ul>
          </section>
          <BattleEditor key={battle.id} battle={battle} open={open} />
        </div>
      )}
    </>
  );
}

export function BattleResultPage() {
  const { battleId = "" } = useParams();
  const query = useBattle(battleId);
  if (query.isPending) return <LoadingCard />;
  if (query.isError)
    return (
      <ErrorPanel error={query.error} retry={() => void query.refetch()} />
    );
  const battle = query.data;
  const result = battle.result;

  return (
    <>
      <PageHeading
        title="Battle result"
        subtitle={battle.problem.title}
        extra={
          <Link to="/battle">
            <Button>Battle history</Button>
          </Link>
        }
      />
      <section className="panel">
        <Tag>{titleCase(battle.state)}</Tag>
        {result ? (
          <>
            <h2>{titleCase(result.reason)}</h2>
            {result.winnerId && (
              <p>
                Winner{" "}
                <strong>
                  <PlayerName id={result.winnerId} />
                </strong>
              </p>
            )}
            <p>Decided {dateTime(result.decidedAt)}</p>
          </>
        ) : (
          <EmptyPanel
            description="The battle has no final result yet."
            action={<Link to={`/battle/${battle.id}`}>Return to battle</Link>}
          />
        )}
        <Link to="/leaderboard">View leaderboard</Link>
      </section>
    </>
  );
}
