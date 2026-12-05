import { describe, expect, it, vi } from "vitest";
import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { App, ConfigProvider } from "antd";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { AuthContext, type AuthState } from "../../src/features/auth/authState";
import { AuthPage } from "../../src/features/auth/AuthPages";
import { AdminRoute } from "../../src/components/Guards";
import { StatusTag } from "../../src/components/Common";
import type { OwnProfile } from "../../src/lib/types";
function ui(element: React.ReactNode, state?: Partial<AuthState>) {
  const auth: AuthState = {
    ready: true,
    signIn: vi.fn(),
    signOut: vi.fn(),
    setProfile: vi.fn(),
    ...state,
  };
  return {
    auth,
    ...render(
      <ConfigProvider>
        <App>
          <MemoryRouter>
            <AuthContext.Provider value={auth}>{element}</AuthContext.Provider>
          </MemoryRouter>
        </App>
      </ConfigProvider>,
    ),
  };
}
describe("accessible auth and permission UX", () => {
  it("collects all backend-required signup fields without social login or verification", () => {
    ui(<AuthPage register />);
    expect(screen.getByLabelText("Username")).toBeVisible();
    expect(screen.getByLabelText("Email")).toBeVisible();
    expect(screen.getByLabelText("Display name")).toBeVisible();
    expect(screen.getByLabelText("Password", { exact: true })).toBeVisible();
    expect(screen.getByLabelText("Confirm password")).toBeVisible();
    expect(
      screen.queryByText(/google|gmail|verify email|forgot password/i),
    ).not.toBeInTheDocument();
  });
  it("preserves password whitespace in login", async () => {
    const { auth } = ui(<AuthPage />);
    await userEvent.type(screen.getByLabelText("Username or email"), "sample");
    await userEvent.type(
      screen.getByLabelText("Password"),
      " synthetic password ",
    );
    await userEvent.click(
      screen.getByRole("button", { name: "Sign in", exact: true }),
    );
    expect(auth.signIn).toHaveBeenCalledWith("sample", " synthetic password ");
  });
  it("hides real admin content from USER role", () => {
    const user: OwnProfile = {
      id: "user",
      username: "sample",
      email: "sample@example.test",
      displayName: "Sample",
      rating: 1200,
      roles: ["USER"],
      createdAt: new Date().toISOString(),
      updatedAt: new Date().toISOString(),
    };
    ui(
      <Routes>
        <Route element={<AdminRoute />}>
          <Route path="/" element={<div>Private admin form</div>} />
        </Route>
      </Routes>,
      { user },
    );
    expect(screen.getByText("Admin access required")).toBeVisible();
    expect(screen.queryByText("Private admin form")).not.toBeInTheDocument();
  });
  it("renders unknown status as neutral text rather than Accepted", () => {
    ui(<StatusTag value="FUTURE_STATE" />);
    expect(screen.getByText("Future State")).toBeVisible();
    expect(screen.queryByText("Accepted")).not.toBeInTheDocument();
  });
});
