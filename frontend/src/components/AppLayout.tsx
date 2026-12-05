import { useState } from "react";
import { Avatar, Button, Drawer, Dropdown, Tag } from "antd";
import {
  CodeOutlined,
  HomeOutlined,
  TrophyOutlined,
  ThunderboltOutlined,
  HistoryOutlined,
  UserOutlined,
  MenuOutlined,
  LogoutOutlined,
  AppstoreOutlined,
  RocketOutlined,
  DownOutlined,
} from "@ant-design/icons";
import {
  Link,
  NavLink,
  Outlet,
  useLocation,
  useNavigate,
} from "react-router-dom";
import { useAuth } from "../features/auth/useAuth";
export function Logo() {
  return (
    <Link className="brand" to="/" aria-label="MeetCode home">
      <span className="brand-mark">
        <CodeOutlined />
      </span>
      <span>MeetCode</span>
    </Link>
  );
}
const navigation = [
  { to: "/", text: "Home", icon: <HomeOutlined /> },
  { to: "/problems", text: "Problems", icon: <CodeOutlined /> },
  { to: "/battle", text: "Battle", icon: <ThunderboltOutlined /> },
  { to: "/recommendations", text: "AI Practice", icon: <RocketOutlined /> },
  { to: "/leaderboard", text: "Leaderboard", icon: <TrophyOutlined /> },
  { to: "/submissions", text: "Submissions", icon: <HistoryOutlined /> },
];
export function AppLayout() {
  const [open, setOpen] = useState(false);
  const [loggingOut, setLoggingOut] = useState(false);
  const { user, ready, signOut } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const logout = async () => {
    setLoggingOut(true);
    const confirmed = await signOut();
    setLoggingOut(false);
    navigate("/signin", { state: { logoutUnconfirmed: !confirmed } });
  };
  const nav = (
    <>
      <div className="nav-label">WORKSPACE</div>
      <nav aria-label="Main navigation">
        {navigation.map((item) => (
          <NavLink
            key={item.to}
            to={item.to}
            end={item.to === "/"}
            onClick={() => setOpen(false)}
            className={({ isActive }) => `nav-item ${isActive ? "active" : ""}`}
          >
            {item.icon}
            <span>{item.text}</span>
          </NavLink>
        ))}
        <div className="nav-divider" />
        <div className="nav-label">ACCOUNT</div>
        <NavLink
          to="/profile"
          onClick={() => setOpen(false)}
          className={({ isActive }) => `nav-item ${isActive ? "active" : ""}`}
        >
          <UserOutlined />
          Profile
        </NavLink>
        {user?.roles.includes("ADMIN") && (
          <NavLink
            to="/admin/problems"
            onClick={() => setOpen(false)}
            className={({ isActive }) => `nav-item ${isActive ? "active" : ""}`}
          >
            <AppstoreOutlined />
            Admin
          </NavLink>
        )}
      </nav>
      <div className="sidebar-note">
        <CodeOutlined />
        <strong>
          A little practice.
          <br />A lot of possibility.
        </strong>
        <p>Your next breakthrough starts with one problem.</p>
      </div>
    </>
  );
  const current = location.pathname.startsWith("/admin")
    ? "Authoring workspace"
    : navigation.find(
        (item) => item.to !== "/" && location.pathname.startsWith(item.to),
      )?.text || "Your coding space";
  return (
    <div className="app-frame">
      <a className="skip-link" href="#main-content">
        Skip to content
      </a>
      <header className="topbar">
        <div className="brand-area">
          <Button
            className="mobile-menu"
            aria-label="Open navigation"
            icon={<MenuOutlined />}
            onClick={() => setOpen(true)}
          />
          <Logo />
        </div>
        <div className="topbar-content">
          <span className="topbar-section">{current}</span>
          <div className="topbar-actions">
            <Tag className="practice-label">Practice. Compete. Improve.</Tag>
            {ready && user ? (
              <Dropdown
                menu={{
                  items: [
                    {
                      key: "profile",
                      label: "My profile",
                      icon: <UserOutlined />,
                      onClick: () => navigate("/profile"),
                    },
                    {
                      key: "logout",
                      label: "Sign out",
                      icon: <LogoutOutlined />,
                      onClick: () => void logout(),
                    },
                  ],
                }}
                trigger={["click"]}
              >
                <Button
                  type="text"
                  className="profile-trigger"
                  loading={loggingOut}
                >
                  <Avatar
                    size={32}
                    style={{ background: "#eeecff", color: "#635beb" }}
                  >
                    {user.displayName[0]?.toUpperCase()}
                  </Avatar>
                  <span>{user.username}</span>
                  <DownOutlined />
                </Button>
              </Dropdown>
            ) : (
              <Link to="/signin">
                <Button type="primary">Sign in</Button>
              </Link>
            )}
          </div>
        </div>
      </header>
      <aside className="sidebar">{nav}</aside>
      <Drawer
        title={<Logo />}
        placement="left"
        open={open}
        onClose={() => setOpen(false)}
        size={260}
      >
        <div className="mobile-nav">{nav}</div>
      </Drawer>
      <main id="main-content" className="main-content" tabIndex={-1}>
        <Outlet />
        <footer className="page-footer">
          MeetCode <span>Keep showing up. Keep getting better.</span>
        </footer>
      </main>
    </div>
  );
}
