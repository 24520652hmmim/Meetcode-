const drafts = new Map<string, string>();
export const draftKey = (
  userId: string,
  problemId: string,
  version: number,
  language: string,
) => `${userId}:${problemId}:${version}:${language}`;
export const draftStore = {
  get: (key: string) => drafts.get(key),
  set: (key: string, value: string) => {
    drafts.set(key, value);
  },
  clear: () => drafts.clear(),
};
