import type { Language, Tier } from "../lib/types";
// Synthetic previews only. These fixtures are never a fallback for failed real APIs.
export const demoSkills: {
  tier: Tier;
  skills: { id: string; label: string; solvedUnique: number }[];
}[] = [
  {
    tier: "FUNDAMENTAL",
    skills: [
      { id: "array", label: "Array", solvedUnique: 12 },
      { id: "string", label: "String", solvedUnique: 8 },
      { id: "sorting", label: "Sorting", solvedUnique: 6 },
    ],
  },
  {
    tier: "INTERMEDIATE",
    skills: [
      { id: "hash-table", label: "Hash Table", solvedUnique: 9 },
      { id: "math", label: "Math", solvedUnique: 5 },
      { id: "binary-search", label: "Binary Search", solvedUnique: 4 },
      { id: "two-pointers", label: "Two Pointers", solvedUnique: 3 },
    ],
  },
  {
    tier: "ADVANCED",
    skills: [
      {
        id: "dynamic-programming",
        label: "Dynamic Programming",
        solvedUnique: 3,
      },
      { id: "backtracking", label: "Backtracking", solvedUnique: 2 },
      { id: "trie", label: "Trie", solvedUnique: 1 },
    ],
  },
];
export const demoRecommendations = [
  {
    id: "sum-two-integers",
    title: "Sum Two Integers",
    difficulty: "EASY" as const,
    skill: "Math",
    reason:
      "Start with a small input/output exercise and make your process feel natural.",
  },
  {
    id: "running-total",
    title: "Running Total",
    difficulty: "EASY" as const,
    skill: "Array",
    reason:
      "Build confidence with a single pass and a simple accumulation pattern.",
  },
  {
    id: "step-patterns",
    title: "Step Patterns",
    difficulty: "MEDIUM" as const,
    skill: "Dynamic Programming",
    reason:
      "Practice turning a small recurrence into a clear, iterative solution.",
  },
];
export const demoTemplates: Record<Language, string> = {
  PYTHON:
    '# Read from standard input and write to standard output.\nimport sys\n\ndef main():\n    data = sys.stdin.read().split()\n    # Write your solution here.\n\nif __name__ == "__main__":\n    main()\n',
  JAVA: "import java.util.*;\n\npublic class Main {\n    public static void main(String[] args) {\n        Scanner input = new Scanner(System.in);\n        // Read stdin and print your answer.\n    }\n}\n",
  CPP: "#include <iostream>\nusing namespace std;\n\nint main() {\n    // Read stdin and print your answer.\n    return 0;\n}\n",
};
export const demoLeaderboard = [
  { rank: 1, username: "AlgoNinja", rating: 1763, battles: 412, wins: 293 },
  { rank: 2, username: "CodePanda", rating: 1721, battles: 389, wins: 268 },
  { rank: 3, username: "DevZero", rating: 1689, battles: 365, wins: 248 },
  { rank: 4, username: "binary_bloom", rating: 1642, battles: 192, wins: 120 },
  { rank: 5, username: "quiet_stack", rating: 1608, battles: 164, wins: 98 },
  { rank: 6, username: "loop_latte", rating: 1574, battles: 152, wins: 86 },
  { rank: 7, username: "purple_pointer", rating: 1539, battles: 128, wins: 73 },
  { rank: 8, username: "sample_coder", rating: 1428, battles: 14, wins: 8 },
];
export const demoBattles = [
  { id: "sample-1", opponent: "CodePanda", result: "Win", delta: 16 },
  { id: "sample-2", opponent: "AlgoNinja", result: "Loss", delta: -16 },
];
