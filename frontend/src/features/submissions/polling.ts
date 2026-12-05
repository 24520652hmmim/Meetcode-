import { isPending } from "../../lib/presentation";
export const POLLING_DEADLINE_MS = 120000;
export function pollInterval(
  status: string | undefined,
  visible: boolean,
  timedOut: boolean,
  errors = 0,
): number | false {
  return isPending(status) && visible && !timedOut
    ? Math.min(10000, 2000 * 2 ** Math.min(errors, 2))
    : false;
}
