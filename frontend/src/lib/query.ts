import { QueryClient } from "@tanstack/react-query";
export const queryClient = new QueryClient({
  defaultOptions: {
    queries: { retry: false, staleTime: 30000, refetchOnWindowFocus: false },
    mutations: { retry: false },
  },
});
export function clearPrivateQueries() {
  void queryClient.cancelQueries({
    predicate: (query) => query.queryKey[0] === "private",
  });
  queryClient.removeQueries({
    predicate: (query) => query.queryKey[0] === "private",
  });
}
