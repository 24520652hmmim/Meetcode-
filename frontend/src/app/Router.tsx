import { lazy, Suspense } from "react";
import { Button, Result } from "antd";
import { Link, Route, Routes } from "react-router-dom";
import { AppLayout } from "../components/AppLayout";
import { AdminRoute, ProtectedRoute } from "../components/Guards";
import { LoadingCard } from "../components/Common";

import { RouteBoundary } from "./ErrorBoundary";
const Auth = lazy(() =>
  import("../features/auth/AuthPages").then((module) => ({
    default: module.AuthPage,
  })),
);
const Home = lazy(() =>
  import("../features/home/HomePage").then((module) => ({
    default: module.HomePage,
  })),
);
const Problems = lazy(() =>
  import("../features/problems/ProblemsPage").then((module) => ({
    default: module.ProblemsPage,
  })),
);
const Workspace = lazy(() =>
  import("../features/problems/WorkspacePage").then((module) => ({
    default: module.WorkspacePage,
  })),
);
const DemoWorkspace = lazy(() =>
  import("../features/problems/DemoWorkspacePage").then((module) => ({
    default: module.DemoWorkspacePage,
  })),
);
const History = lazy(() =>
  import("../features/submissions/SubmissionPages").then((module) => ({
    default: module.SubmissionHistoryPage,
  })),
);
const Submission = lazy(() =>
  import("../features/submissions/SubmissionPages").then((module) => ({
    default: module.SubmissionResultPage,
  })),
);
const Profile = lazy(() =>
  import("../features/profile/ProfilePage").then((module) => ({
    default: module.ProfilePage,
  })),
);
const Admin = lazy(() =>
  import("../features/admin/AdminPage").then((module) => ({
    default: module.AdminPage,
  })),
);
const Lobby = lazy(() =>
  import("../features/battle/BattlePages").then((module) => ({
    default: module.BattleLobbyPage,
  })),
);
const Matchmaking = lazy(() =>
  import("../features/battle/BattlePages").then((module) => ({
    default: module.MatchmakingPage,
  })),
);
const LiveBattle = lazy(() =>
  import("../features/battle/BattlePages").then((module) => ({
    default: module.LiveBattlePage,
  })),
);
const BattleResult = lazy(() =>
  import("../features/battle/BattlePages").then((module) => ({
    default: module.BattleResultPage,
  })),
);
const Leaderboard = lazy(() =>
  import("../features/leaderboard/LeaderboardPage").then((module) => ({
    default: module.LeaderboardPage,
  })),
);
const Recommendations = lazy(() =>
  import("../features/recommendations/RecommendationsPage").then((module) => ({
    default: module.RecommendationsPage,
  })),
);
export function Router() {
  return (
    <RouteBoundary>
      <Suspense fallback={<LoadingCard />}>
        <Routes>
          <Route path="/signin" element={<Auth />} />
          <Route path="/signup" element={<Auth register />} />
          <Route element={<AppLayout />}>
            <Route index element={<Home />} />
            <Route path="/problems" element={<Problems />} />
            <Route path="/problems/:problemId" element={<Workspace />} />
            <Route element={<ProtectedRoute />}>
              <Route path="/submissions" element={<History />} />
              <Route
                path="/submissions/:submissionId"
                element={<Submission />}
              />
              <Route path="/profile" element={<Profile />} />
              <Route path="/battle" element={<Lobby />} />
              <Route path="/battle/matchmaking" element={<Matchmaking />} />
              <Route path="/battle/:battleId" element={<LiveBattle />} />
              <Route
                path="/battle/:battleId/result"
                element={<BattleResult />}
              />
              <Route path="/leaderboard" element={<Leaderboard />} />
              <Route path="/recommendations" element={<Recommendations />} />
              <Route path="/demo/problems/:id" element={<DemoWorkspace />} />
              <Route element={<AdminRoute />}>
                <Route path="/admin/problems" element={<Admin />} />
              </Route>
            </Route>
            <Route
              path="*"
              element={
                <Result
                  status="404"
                  title="A little off the path"
                  subTitle="This page does not exist. Your next challenge is still waiting."
                  extra={
                    <Link to="/problems">
                      <Button type="primary">Back to problems</Button>
                    </Link>
                  }
                />
              }
            />
          </Route>
        </Routes>
      </Suspense>
    </RouteBoundary>
  );
}
