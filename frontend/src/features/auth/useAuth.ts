import { useContext } from "react";
import { AuthContext } from "./authState";
export function useAuth() {
  const context = useContext(AuthContext);
  if (!context) throw new Error("AuthProvider missing");
  return context;
}
