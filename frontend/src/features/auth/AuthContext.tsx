import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { authHttp } from "../../lib/transport";
import { session, withSessionLock } from "../../lib/session";
import { api } from "../../lib/api";
import { clearPrivateQueries } from "../../lib/query";
import { draftStore } from "../problems/drafts";
import { normalizeError } from "../../lib/errors";
import type { ApiEnvelope, OwnProfile, TokenResponse } from "../../lib/types";
import { AuthContext } from "./authState";
export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<OwnProfile>();
  const [ready, setReady] = useState(false);
  const [issue, setIssue] = useState<string>();
  const operation = useRef(0);
  const clear = useCallback(() => {
    setUser(undefined);
    clearPrivateQueries();
    draftStore.clear();
  }, []);
  useEffect(
    () =>
      session.subscribe((event) => {
        if (event !== "token") {
          clear();
          setReady(true);
        }
      }),
    [clear],
  );
  useEffect(() => {
    let active = true;
    const current = ++operation.current;
    async function bootstrap() {
      try {
        await session.refresh();
        const profile = await api.me();
        if (active && current === operation.current) setUser(profile);
      } catch (error) {
        const failure = normalizeError(error);
        if (
          active &&
          current === operation.current &&
          ![401, 403].includes(failure.status) &&
          failure.code !== "CANCELLED"
        )
          setIssue(
            "Your session could not be restored. You can try signing in.",
          );
      } finally {
        if (active && current === operation.current) setReady(true);
      }
    }
    void bootstrap();
    return () => {
      active = false;
    };
  }, []);
  const signIn = async (identifier: string, password: string) => {
    ++operation.current;
    session.beginLogin();
    setIssue(undefined);
    const response = await authHttp.post<ApiEnvelope<TokenResponse>>(
      "/auth/login",
      { identifier: identifier.trim(), password },
    );
    session.login(response.data.data);
    try {
      const profile = await api.me();
      clearPrivateQueries();
      setUser(profile);
      setReady(true);
    } catch (error) {
      session.clear("expired");
      throw error;
    }
  };
  const signOut = async () => {
    ++operation.current;
    session.pause();
    let confirmed = false;
    try {
      await withSessionLock(() => authHttp.post("/auth/logout"));
      confirmed = true;
      setIssue(undefined);
    } catch {
      setIssue(
        "Local session cleared. Server logout was not confirmed; retry to revoke the refresh cookie.",
      );
    } finally {
      session.clear("logout");
      clear();
      setReady(true);
    }
    return confirmed;
  };
  return (
    <AuthContext.Provider
      value={{ user, ready, issue, signIn, signOut, setProfile: setUser }}
    >
      {children}
    </AuthContext.Provider>
  );
}
