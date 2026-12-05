import { Navigate, Outlet, useLocation } from "react-router-dom";
import { Result, Spin } from "antd";
import { useAuth } from "../features/auth/useAuth";
export function ProtectedRoute() {
  const { user, ready } = useAuth();
  const location = useLocation();
  if (!ready)
    return (
      <div className="restore-session" role="status">
        <Spin />
        <p>Restoring your session…</p>
      </div>
    );
  if (!user)
    return (
      <Navigate
        to="/signin"
        replace
        state={{ from: location.pathname + location.search }}
      />
    );
  return <Outlet />;
}
export function AdminRoute() {
  const { user } = useAuth();
  return user?.roles.includes("ADMIN") ? (
    <Outlet />
  ) : (
    <Result
      status="403"
      title="Admin access required"
      subTitle="Your account does not have authoring permissions."
    />
  );
}
