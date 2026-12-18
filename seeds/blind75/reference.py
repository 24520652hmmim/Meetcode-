"""Build stdin/stdout adapters against the pinned DSA source checkout."""

from dataclasses import dataclass
from pathlib import Path
import os
import re
import shlex
import subprocess


LOCAL_REFERENCES = {3, 4, 11, 21, 74}


REVISION = "dca850b0ef11a56b5ed5dadaec00a7bff3fefc6c"


@dataclass(frozen=True)
class Reference:
    file: str
    selector: str = "Solution"
    dependencies: tuple[str, ...] = ()
    adapter: str = ""


# Select the exact declaration when the source lists several solutions in one file.
REFERENCES = {
    1: Reference("Java/problem1.java"),
    2: Reference("53", "Solution:4"),
    5: Reference("53", "Solution:4"),
    6: Reference("152", adapter="maximum-product"),
    7: Reference("153"),
    8: Reference("33", adapter="linear-rotated-search"),
    9: Reference("15"),
    10: Reference("11"),
    12: Reference("191", "Solution:3"),
    13: Reference("338", "Solution:2"),
    14: Reference("268"),
    15: Reference("190", adapter="unsigned-reverse-bits"),
    16: Reference("70", "Solution:3", adapter="wide-climbing-stairs"),
    17: Reference("322", "Solution:3"),
    18: Reference("300_2", "Solution:3"),
    19: Reference("1143", "Solution:2"),
    20: Reference("139", adapter="bounded-word-break"),
    22: Reference("198", "Solution:6"),
    23: Reference("213"),
    24: Reference("91", adapter="wide-decode-ways"),
    25: Reference("62", "Solution:5", adapter="wide-unique-paths"),
    26: Reference("55", adapter="bounded-jump-game"),
    27: Reference("133", "Solution1", ("Node",)),
    28: Reference("207", "Solution:3"),
    29: Reference("417", adapter="pacific-atlantic-bfs"),
    30: Reference("200", "Solution:2"),
    31: Reference("128"),
    32: Reference("269", "Solution:2", adapter="alien-order-ties"),
    33: Reference("261", dependencies=("DSU",)),
    34: Reference("323", "Solution:3", ("DSU",)),
    35: Reference("57", "Solution:2"),
    36: Reference("56"),
    37: Reference("435", adapter="backward-interval-dp"),
    38: Reference("253", "Solution:2", ("Interval",)),
    39: Reference("253", "Solution:2", ("Interval",)),
    40: Reference("206", dependencies=("ListNode",)),
    41: Reference("141", dependencies=("ListNode",)),
    42: Reference("21", dependencies=("ListNode",)),
    43: Reference("23", dependencies=("ListNode",)),
    44: Reference("19", dependencies=("ListNode",)),
    45: Reference("143", dependencies=("ListNode",)),
    46: Reference("73", "Solution:2"),
    47: Reference("54", "Solution:2"),
    48: Reference("48"),
    49: Reference("79"),
    50: Reference("3"),
    51: Reference("424", "Solution:2"),
    52: Reference("76", "Solution:2"),
    53: Reference("49"),
    54: Reference("49"),
    55: Reference("20"),
    56: Reference("5"),
    57: Reference("5"),
    58: Reference("647"),
    59: Reference("271"),
    60: Reference("102", "Solution:2", ("TreeNode",)),
    61: Reference("100", "Solution:3", ("TreeNode",)),
    62: Reference("226", "Solution:2", ("TreeNode",)),
    63: Reference("124", "Solution:2", ("TreeNode",)),
    64: Reference("102", "Solution:2", ("TreeNode",)),
    65: Reference("297", "Codec", ("TreeNode",)),
    66: Reference("572", "Solution:2", ("TreeNode",)),
    67: Reference("105", dependencies=("TreeNode",)),
    68: Reference("98", "Solution:2", ("TreeNode",)),
    69: Reference("102", "Solution:2", ("TreeNode",)),
    70: Reference("236", dependencies=("TreeNode",)),
    71: Reference("208", "Trie:2", ("node",)),
    72: Reference("211", "WordDictionary:2", ("node",)),
    73: Reference("212", "Solution:4", ("Node:2", "Trie:2")),
    75: Reference("295", "MedianFinder:2"),
}

# Preserve offsets in the upstream text while ignoring braces inside comments and literals.
NON_CODE = re.compile(r'//[^\n]*|/\*.*?\*/|"(?:\\.|[^"\\])*"|\'(?:\\.|[^\'\\])*\'', re.S)


def declaration(source, selector):
    name, _, occurrence = selector.partition(":")
    masked = NON_CODE.sub(lambda match: " " * len(match[0]), source)
    matches = list(re.finditer(rf"\b(?:class|struct)\s+{re.escape(name)}\s*\{{", masked))
    match = matches[int(occurrence or 1) - 1]
    depth = 1
    for brace in re.finditer(r"[{}]", masked[match.end():]):
        depth += 1 if brace[0] == "{" else -1
        if depth == 0:
            return source[match.start():match.end() + brace.end()] + ";"
    raise ValueError(f"unclosed declaration {selector}")


def replace_once(source, before, after):
    if source.count(before) != 1:
        raise ValueError(f"expected one upstream fragment: {before}")
    return source.replace(before, after, 1)


def adapt(source, adaptation):
    # Adjust representations where the MeetCode statement has a wider domain.
    if adaptation == "linear-rotated-search":
        # The file contains two search methods with the same signature. Use the linear reference.
        second = source.rindex("    int search(")
        return source[:second] + "};"
    if adaptation == "bounded-word-break":
        source = replace_once(source, "dp[0] = true;", """dp[0] = true;
        int max_length = 0;
        for (const auto& word : wordDict) max_length = max(max_length, static_cast<int>(word.size()));""")
        return replace_once(source, "for(int j = 0; j < i; j++)",
                            "for(int j = max(0, i - max_length); j < i; j++)")
    if adaptation == "bounded-jump-game":
        source = replace_once(source, "if(nums[0] != 0) dp[0] = true;\n        else return false;", "dp[0] = true;")
        source = replace_once(source, "j <= nums[i];", "j <= nums[i] && i + j < n;")
        return replace_once(source, "if(j == n - 1)", "if(i + j == n - 1)")
    if adaptation == "pacific-atlantic-bfs":
        start = source.index("    vector<vector<int>> pacificAtlantic_bitwise")
        return "class Solution {\npublic:\n" + source[start:]
    if adaptation == "backward-interval-dp":
        return replace_once(source, "int i = n - 1; i >= 0; i++", "int i = n - 1; i >= 0; i--")
    if adaptation == "maximum-product":
        start = source.index("    int maxProduct_dp")
        source = "class Solution {\npublic:\n" + source[start:]
        source = replace_once(source, "int maxProduct_dp(vector<int>& nums)", "long long maxProduct(vector<long long>& nums)")
        source = replace_once(source, "int ans = nums[0];", "long long ans = nums[0];")
        return replace_once(source, "int prefix = 0, suffix = 0;", "long long prefix = 0, suffix = 0;")
    if adaptation == "unsigned-reverse-bits":
        source = replace_once(source, "int reverseBits(int n)", "uint32_t reverseBits(uint32_t n)")
        return replace_once(source, "int ans = 0;", "uint32_t ans = 0;")
    if adaptation == "wide-climbing-stairs":
        source = replace_once(source, "int climbStairs", "unsigned __int128 climbStairs")
        source = replace_once(source, "int one = 1, two = 1;", "unsigned __int128 one = 1, two = 1;")
        return replace_once(source, "int temp = one;", "unsigned __int128 temp = one;")
    if adaptation == "wide-decode-ways":
        source = replace_once(source, "int numDecodings", "long long numDecodings")
        return replace_once(source, "vector<int> dp", "vector<long long> dp")
    if adaptation == "wide-unique-paths":
        source = replace_once(source, "int uniquePaths", "long long uniquePaths")
        return replace_once(source, "vector<int> dp", "vector<long long> dp")
    if adaptation == "alien-order-ties":
        return replace_once(source, "queue<char> q;", "priority_queue<char, vector<char>, greater<char>> q;").replace("q.front()", "q.top()")
    return source


def run(command, *, data=None, timeout, label):
    try:
        completed = subprocess.run(command, input=data, capture_output=True, timeout=timeout, check=True)
    except subprocess.CalledProcessError as error:
        detail = error.stderr.decode(errors="replace").strip()
        raise ValueError(f"{label} failed (exit {error.returncode}): {detail}") from error
    except subprocess.TimeoutExpired as error:
        raise ValueError(f"{label} exceeded {timeout}s") from error
    return completed.stdout


def check_checkout(repo):
    run(["git", "-C", str(repo), "cat-file", "-e", f"{REVISION}^{{commit}}"],
        timeout=10, label=f"Find pinned DSA commit {REVISION}; fetch it into the local checkout if missing")


def build(repo, directory, number):
    directory.mkdir()
    if number in LOCAL_REFERENCES:
        path = "MeetCode reference.cpp"
        parts = []
    else:
        reference = REFERENCES[number]
        # Read tracked bytes directly from the pinned commit.
        path = reference.file if number == 1 else f"blind75/{reference.file}.cpp"
        upstream = run(
            ["git", "-C", str(repo), "show", f"{REVISION}:{path}"],
            timeout=10, label=f"Read {path}",
        ).decode()
        if number == 1:
            (directory / "problem1.java").write_text(upstream, encoding="utf-8")
            adapter = Path(__file__).with_name("TwoSumReference.java")
            run(["javac", "-d", str(directory), str(directory / "problem1.java"), str(adapter)],
                timeout=45, label=f"Compile {path}")
            return ["java", "-cp", str(directory), "TwoSumReference"]
        parts = [declaration(upstream, selector) for selector in reference.dependencies]
        parts.append(adapt(declaration(upstream, reference.selector), reference.adapter))
    (directory / "solution.inc").write_text("\n\n".join(parts), encoding="utf-8")
    binary = directory / "reference"
    adapter = Path(__file__).with_name("reference.cpp")
    compiler = shlex.split(os.environ.get("CXX", "c++"))
    run([*compiler, "-std=c++20", "-O2", "-I", str(directory), f"-DPROBLEM={number}",
         str(adapter), "-o", str(binary)], timeout=45, label=f"Compile {path}")
    return [str(binary)]


def answer(command, input_text, label):
    data = (input_text + "\n").encode("utf-8")
    stdout = run(command, data=data, timeout=15, label=label)
    if not stdout.endswith(b"\n"):
        raise ValueError(f"{label}: missing final newline in reference output")
    return stdout[:-1].decode("utf-8")
