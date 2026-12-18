import { createContext } from "react";
import type { OwnProfile } from "../../lib/types";
export interface AuthState {
  user?: OwnProfile;
  ready: boolean;
  issue?: string;
  signIn: (identifier: string, password: string) => Promise<void>;
  signOut: () => Promise<boolean>;
  setProfile: (user: OwnProfile) => void;
}
export const AuthContext = createContext<AuthState | undefined>(undefined);
