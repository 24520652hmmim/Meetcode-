import { useQuery } from "@tanstack/react-query";
import { api } from "../../lib/api";

export function useProblemTitle(problemId = "") {
  return useQuery({
    queryKey: ["public", "problem", problemId],
    queryFn: ({ signal }) => api.problem(problemId, signal),
    enabled: Boolean(problemId),
    select: (problem) => problem.title,
  });
}
