import axios from "axios";
import { env } from "./env";
export const authHttp = axios.create({
  baseURL: env.apiBase,
  timeout: 10000,
  withCredentials: true,
});
export const http = axios.create({ baseURL: env.apiBase, timeout: 10000 });
