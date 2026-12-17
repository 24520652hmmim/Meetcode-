#include <algorithm>
#include <bit>
#include <bitset>
#include <climits>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <deque>
#include <functional>
#include <iostream>
#include <limits>
#include <list>
#include <map>
#include <numeric>
#include <queue>
#include <set>
#include <sstream>
#include <stdexcept>
#include <string>
#include <tuple>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#include <vector>
using namespace std;
using uint = unsigned int;
using ll = long long;

// The selected upstream declaration and its types are extracted at generation time.
#include "solution.inc"

template<class T = int> T read() {
    T value{};
    if (!(cin >> value)) throw runtime_error("unexpected end of input");
    return value;
}

template<class T = int> vector<T> values(int n) {
    if (n < 0) throw runtime_error("negative count");
    vector<T> result(n);
    for (auto& value : result) value = read<T>();
    return result;
}

template<class T = int> vector<T> counted() { return values<T>(read()); }

template<class T = int> vector<vector<T>> matrix(int rows, int cols) {
    vector<vector<T>> result(rows);
    for (auto& row : result) row = values<T>(cols);
    return result;
}

vector<vector<char>> board(int rows, int cols) {
    vector<vector<char>> result;
    for (int i = 0; i < rows; ++i) {
        auto row = read<string>();
        if (row.size() != static_cast<size_t>(cols)) throw runtime_error("invalid row length");
        result.emplace_back(row.begin(), row.end());
    }
    return result;
}

template<class T> void emit(const vector<T>& result) {
    if (result.empty()) cout << "NONE";
    for (size_t i = 0; i < result.size(); ++i) {
        if (i) cout << ' ';
        cout << result[i];
    }
}

template<class T> vector<T> flatten(const vector<vector<T>>& rows) {
    vector<T> result;
    for (const auto& row : rows) result.insert(result.end(), row.begin(), row.end());
    return result;
}

#if PROBLEM >= 40 && PROBLEM <= 45
vector<ListNode*> linked(int n) {
    vector<ListNode*> result;
    for (int value : values(n)) {
        auto* node = new ListNode(value);
        node->next = nullptr;
        if (!result.empty()) result.back()->next = node;
        result.push_back(node);
    }
    return result;
}

ListNode* head(const vector<ListNode*>& nodes) { return nodes.empty() ? nullptr : nodes.front(); }

void emit_list(ListNode* node) {
    vector<int> result;
    unordered_set<ListNode*> visited;
    for (; node; node = node->next) {
        if (!visited.insert(node).second) throw runtime_error("cycle in reference result");
        result.push_back(node->val);
    }
    emit(result);
}
#endif

#if PROBLEM >= 60 && PROBLEM <= 70
TreeNode* read_tree(int n) {
    const auto tokens = values<string>(n);
    if (tokens.empty() || tokens.front() == "null") return nullptr;
    auto make = [](const string& token) {
#if PROBLEM == 65 || PROBLEM == 70
        auto* node = new TreeNode(stoi(token));
#else
        auto* node = new TreeNode();
        node->val = stoi(token);
#endif
        node->left = node->right = nullptr;
        return node;
    };
    auto* root = make(tokens.front());
    queue<TreeNode*> pending;
    pending.push(root);
    size_t i = 1;
    while (i < tokens.size()) {
        if (pending.empty()) throw runtime_error("invalid tree encoding");
        auto* node = pending.front();
        pending.pop();
        for (auto* child : {&node->left, &node->right}) {
            if (i == tokens.size()) break;
            if (tokens[i] != "null") {
                *child = make(tokens[i]);
                pending.push(*child);
            }
            ++i;
        }
    }
    return root;
}

void emit_tree(TreeNode* root) {
    vector<string> result;
    queue<TreeNode*> pending;
    pending.push(root);
    while (!pending.empty()) {
        auto* node = pending.front();
        pending.pop();
        result.push_back(node ? to_string(node->val) : "null");
        if (node) {
            pending.push(node->left);
            pending.push(node->right);
        }
    }
    while (!result.empty() && result.back() == "null") result.pop_back();
    emit(result);
}
#endif

void solve() {
#if PROBLEM == 2
    auto prices = counted();
    vector<int> changes;
    for (size_t i = 1; i < prices.size(); ++i) changes.push_back(prices[i] - prices[i - 1]);
    cout << (changes.empty() ? 0 : max(0, Solution().maxSubArray(changes)));
#elif PROBLEM == 3
    auto nums = counted();
    sort(nums.begin(), nums.end());
    cout << (adjacent_find(nums.begin(), nums.end()) != nums.end());
#elif PROBLEM == 4
    auto nums = counted<long long>();
    vector<long long> result(nums.size(), 0);
    int zeroes = count(nums.begin(), nums.end(), 0);
    if (zeroes < 2) {
        __int128 product = 1;
        for (long long value : nums) {
            if (value != 0) product *= value;
        }
        for (size_t i = 0; i < nums.size(); ++i) {
            if (nums[i] == 0) result[i] = static_cast<long long>(product);
            else if (zeroes == 0) result[i] = static_cast<long long>(product / nums[i]);
        }
    }
    emit(result);
#elif PROBLEM == 5
    auto nums = counted(); cout << Solution().maxSubArray(nums);
#elif PROBLEM == 6
    auto nums = counted<long long>(); cout << Solution().maxProduct(nums);
#elif PROBLEM == 7
    auto nums = counted(); cout << Solution().findMin(nums);
#elif PROBLEM == 8
    int n = read(), target = read(); auto nums = values(n); cout << Solution().search(nums, target);
#elif PROBLEM == 9
    auto nums = counted();
    auto triples = Solution().threeSum(nums);
    for (auto& triple : triples) sort(triple.begin(), triple.end());
    sort(triples.begin(), triples.end());
    triples.erase(unique(triples.begin(), triples.end()), triples.end());
    cout << triples.size();
    for (int value : flatten(triples)) cout << ' ' << value;
#elif PROBLEM == 10
    auto nums = counted(); cout << Solution().maxArea(nums);
#elif PROBLEM == 11
    auto a = static_cast<uint32_t>(read<int32_t>());
    auto b = static_cast<uint32_t>(read<int32_t>());
    cout << bit_cast<int32_t>(a + b);
#elif PROBLEM == 12
    cout << Solution().hammingWeight(read<uint32_t>());
#elif PROBLEM == 13
    emit(Solution().countBits(read()));
#elif PROBLEM == 14
    auto nums = counted(); cout << Solution().missingNumber_xo(nums);
#elif PROBLEM == 15
    cout << Solution().reverseBits(read<uint32_t>());
#elif PROBLEM == 16
    auto answer = Solution().climbStairs(read());
    string digits;
    do {
        digits.push_back(static_cast<char>('0' + answer % 10));
        answer /= 10;
    } while (answer);
    reverse(digits.begin(), digits.end());
    cout << digits;
#elif PROBLEM == 17
    int n = read(), amount = read(); auto coins = values(n); cout << Solution().coinChange(coins, amount);
#elif PROBLEM == 18
    auto nums = counted(); cout << Solution().lengthOfLIS(nums);
#elif PROBLEM == 19
    auto a = read<string>(), b = read<string>(); cout << Solution().longestCommonSubsequence(a, b);
#elif PROBLEM == 20
    auto word = read<string>(); auto dictionary = counted<string>();
    cout << Solution().wordBreak(word, dictionary);
#elif PROBLEM == 21
    int n = read(), target = read();
    auto nums = values(n);
    vector<long long> memo(target + 1, -1);
    memo[0] = 1;
    auto ways = [&](auto&& self, int remaining) -> long long {
        auto& result = memo[remaining];
        if (result != -1) return result;
        result = 0;
        for (int value : nums) {
            if (value <= remaining) result += self(self, remaining - value);
        }
        return result;
    };
    cout << ways(ways, target);
#elif PROBLEM == 22 || PROBLEM == 23
    auto nums = counted(); cout << Solution().rob(nums);
#elif PROBLEM == 24
    cout << Solution().numDecodings(read<string>());
#elif PROBLEM == 25
    int rows = read(), cols = read(); cout << Solution().uniquePaths(rows, cols);
#elif PROBLEM == 26
    auto nums = counted(); cout << Solution().canJump(nums);
#elif PROBLEM == 27
    int n = read(), m = read(); auto edges = matrix(m, 2);
    vector<Node*> nodes(n + 1);
    for (int i = 1; i <= n; ++i) nodes[i] = new Node(i);
    for (const auto& edge : edges) {
        nodes.at(edge[0])->neighbors.push_back(nodes.at(edge[1]));
        nodes.at(edge[1])->neighbors.push_back(nodes.at(edge[0]));
    }
    auto* root = Solution1().cloneGraph(nodes[1]);
    set<int> labels;
    set<pair<int, int>> found_edges;
    queue<Node*> pending;
    pending.push(root);
    labels.insert(root->val);
    while (!pending.empty()) {
        auto* node = pending.front();
        pending.pop();
        for (auto* next : node->neighbors) {
            if (labels.insert(next->val).second) pending.push(next);
            found_edges.insert(minmax(node->val, next->val));
        }
    }
    emit(vector<int>(labels.begin(), labels.end()));
    cout << '\n';
    vector<int> flat;
    for (auto [a, b] : found_edges) { flat.push_back(a); flat.push_back(b); }
    emit(flat);
#elif PROBLEM == 28 || PROBLEM == 33 || PROBLEM == 34
    int n = read(), m = read(); auto edges = matrix(m, 2);
#if PROBLEM == 28
    cout << Solution().canFinish(n, edges);
#elif PROBLEM == 33
    cout << Solution().validTree_bfs(n, edges);
#else
    cout << Solution().countComponents(n, edges);
#endif
#elif PROBLEM == 29
    int rows = read(), cols = read(); auto heights = matrix(rows, cols);
    auto cells = Solution().pacificAtlantic_bitwise(heights);
    sort(cells.begin(), cells.end());
    cout << cells.size();
    for (int value : flatten(cells)) cout << ' ' << value;
#elif PROBLEM == 30
    int rows = read(), cols = read(); auto grid = board(rows, cols);
    cout << Solution().numIslands(grid);
#elif PROBLEM == 31
    auto nums = counted(); cout << Solution().longestConsecutive(nums);
#elif PROBLEM == 32
    auto words = counted<string>(); auto order = Solution().foreignDictionary(words);
    cout << (order.empty() ? "INVALID" : order);
#elif PROBLEM == 35
    auto intervals = matrix(read(), 2); auto added = values(2);
    emit(flatten(Solution().insert(intervals, added)));
#elif PROBLEM == 36
    auto intervals = matrix(read(), 2); emit(flatten(intervals.empty() ? intervals : Solution().merge(intervals)));
#elif PROBLEM == 37
    auto intervals = matrix(read(), 2); cout << (intervals.empty() ? 0 : Solution().eraseOverlapIntervals(intervals));
#elif PROBLEM == 38 || PROBLEM == 39
    auto pairs = matrix(read(), 2);
    vector<Interval> intervals;
    for (const auto& pair : pairs) intervals.emplace_back(pair[0], pair[1]);
    int rooms = intervals.empty() ? 0 : Solution().minMeetingRooms(intervals);
#if PROBLEM == 38
    cout << (rooms <= 1);
#else
    cout << rooms;
#endif
#elif PROBLEM == 40
    emit_list(Solution().reverseList(head(linked(read()))));
#elif PROBLEM == 41
    int n = read(), tail = read(); auto nodes = linked(n);
    if (tail >= 0) nodes.back()->next = nodes.at(tail);
    cout << Solution().hasCycle(head(nodes));
#elif PROBLEM == 42
    int n = read(), m = read(); auto a = linked(n), b = linked(m);
    emit_list(Solution().mergeTwoLists(head(a), head(b)));
#elif PROBLEM == 43
    int k = read(); vector<ListNode*> heads;
    for (int i = 0; i < k; ++i) heads.push_back(head(linked(read())));
    emit_list(Solution().mergeKLists1(heads));
#elif PROBLEM == 44
    int n = read(), k = read(); auto nodes = linked(n);
    emit_list(Solution().removeNthFromEnd(head(nodes), k));
#elif PROBLEM == 45
    auto nodes = linked(read()); auto* first = head(nodes);
    Solution().reorderList2(first); emit_list(first);
#elif PROBLEM == 46 || PROBLEM == 47
    int rows = read(), cols = read(); auto grid = matrix(rows, cols);
#if PROBLEM == 46
    Solution().setZeroes(grid); emit(flatten(grid));
#else
    emit(Solution().spiralOrder(grid));
#endif
#elif PROBLEM == 48
    int n = read(); auto grid = matrix(n, n); Solution().rotate(grid); emit(flatten(grid));
#elif PROBLEM == 49 || PROBLEM == 73
    int rows = read(), cols = read(); auto grid = board(rows, cols);
#if PROBLEM == 49
    cout << Solution().exist(grid, read<string>());
#else
    auto words = counted<string>(); auto matches = Solution().findWords(grid, words);
    sort(matches.begin(), matches.end());
    matches.erase(unique(matches.begin(), matches.end()), matches.end());
    emit(matches);
#endif
#elif PROBLEM == 50
    cout << Solution().lengthOfLongestSubstring(read<string>());
#elif PROBLEM == 51
    auto word = read<string>(); cout << Solution().characterReplacement(word, read());
#elif PROBLEM == 52
    auto source = read<string>(), target = read<string>(); auto result = Solution().minWindow(source, target);
    cout << (result.empty() ? "NONE" : result);
#elif PROBLEM == 53
    auto words = values<string>(2);
    cout << (Solution().groupAnagrams(words).size() == 1);
#elif PROBLEM == 54
    auto words = counted<string>(); auto groups = Solution().groupAnagrams(words);
    for (auto& group : groups) sort(group.begin(), group.end());
    sort(groups.begin(), groups.end());
    if (groups.empty()) cout << "NONE";
    for (size_t i = 0; i < groups.size(); ++i) {
        if (i) cout << '\n';
        emit(groups[i]);
    }
#elif PROBLEM == 55
    cout << Solution().isValid(read<string>());
#elif PROBLEM == 56
    string input, clean;
    getline(cin, input);
    for (char ch : input) {
        if (ch >= 'A' && ch <= 'Z') clean += static_cast<char>(ch - 'A' + 'a');
        else if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) clean += ch;
    }
    cout << (Solution().longestPalindrome_0n(clean).size() == clean.size());
#elif PROBLEM == 57
    cout << Solution().longestPalindrome_2n(read<string>());
#elif PROBLEM == 58
    cout << Solution().countSubstrings_n2(read<string>());
#elif PROBLEM == 59
    // Map the delimiter only at length-prefix boundaries. Preserve the payload verbatim.
    auto convert = [](string text, char from, char to) {
        size_t offset = 0;
        while (offset < text.size()) {
            auto delimiter = text.find(from, offset);
            if (delimiter == string::npos) throw runtime_error("missing length delimiter");
            size_t length = stoull(text.substr(offset, delimiter - offset));
            text[delimiter] = to;
            offset = delimiter + 1 + length;
            if (offset > text.size()) throw runtime_error("truncated string");
        }
        return text;
    };
    auto mode = read<string>();
    string text;
    if (mode == "ENCODE") {
        int n = read();
        getline(cin, text);
        vector<string> strings(n);
        for (auto& value : strings) getline(cin, value);
        auto result = convert(Solution().encode(strings), '#', ':');
        cout << (result.empty() ? "NONE" : result);
    } else {
        getline(cin, text);
        getline(cin, text);
        auto strings = Solution().decode(text == "NONE" ? "" : convert(text, ':', '#'));
        if (strings.empty()) cout << "NONE";
        for (size_t i = 0; i < strings.size(); ++i) {
            if (i) cout << '\n';
            cout << strings[i];
        }
    }
#elif PROBLEM == 60
    cout << Solution().levelOrder(read_tree(read())).size();
#elif PROBLEM == 61
    auto* first = read_tree(read()); auto* second = read_tree(read()); cout << Solution().isSameTree(first, second);
#elif PROBLEM == 62
    emit_tree(Solution().invertTree(read_tree(read())));
#elif PROBLEM == 63
    cout << Solution().maxPathSum(read_tree(read()));
#elif PROBLEM == 64
    auto levels = Solution().levelOrder(read_tree(read()));
    if (levels.empty()) cout << "NONE";
    for (size_t i = 0; i < levels.size(); ++i) {
        if (i) cout << '\n';
        emit(levels[i]);
    }
#elif PROBLEM == 65
    auto mode = read<string>();
    int n = read();
    Codec codec;
    if (mode == "SERIALIZE") {
        auto encoded = codec.serialize(read_tree(n));
        vector<string> tokens;
        size_t index = 0;
        auto translate = [&](auto&& self) -> void {
            if (index == encoded.size() || encoded[index] == ')') {
                tokens.push_back("null");
                return;
            }
            size_t end = encoded.find_first_of("()", index);
            if (end == string::npos) end = encoded.size();
            tokens.push_back(encoded.substr(index, end - index));
            index = end;
            for (int child = 0; child < 2; ++child) {
                if (index < encoded.size() && encoded[index] == '(') {
                    ++index;
                    self(self);
                    if (index == encoded.size() || encoded[index++] != ')') {
                        throw runtime_error("invalid DSA tree encoding");
                    }
                } else {
                    tokens.push_back("null");
                }
            }
        };
        translate(translate);
        if (index != encoded.size()) throw runtime_error("unconsumed DSA tree encoding");
        emit(tokens);
    } else {
        auto tokens = values<string>(n);
        size_t index = 0;
        auto translate = [&](auto&& self) -> string {
            const auto& token = tokens.at(index++);
            if (token == "null") return "";
            auto left = self(self), right = self(self);
            return token + "(" + left + ")(" + right + ")";
        };
        auto encoded = translate(translate);
        if (index != tokens.size()) throw runtime_error("unconsumed MeetCode tree encoding");
        emit_tree(codec.deserialize(encoded));
    }
#elif PROBLEM == 66
    auto* root = read_tree(read()); auto* candidate = read_tree(read());
    cout << (!candidate || Solution().isSubtree(root, candidate));
#elif PROBLEM == 67
    int n = read(); auto preorder = values(n), inorder = values(n);
    emit_tree(n == 0 ? nullptr : Solution().buildTree(preorder, inorder));
#elif PROBLEM == 68
    cout << Solution().isValidBST(read_tree(read()));
#elif PROBLEM == 69
    int n = read(), k = read();
    auto ordered = flatten(Solution().levelOrder(read_tree(n)));
    nth_element(ordered.begin(), ordered.begin() + k - 1, ordered.end());
    cout << ordered.at(k - 1);
#elif PROBLEM == 70
    int n = read(), p = read(), q = read(); auto* root = read_tree(n);
    auto lookup = [root](int key) {
        auto* node = root;
        while (node && node->val != key) node = key < node->val ? node->left : node->right;
        if (!node) throw runtime_error("missing BST key");
        return node;
    };
    auto solution = Solution{};
    cout << solution.lowestCommonAncestor(root, lookup(p), lookup(q))->val;
#elif PROBLEM == 74
    int n = read(), k = read();
    map<int, int> counts;
    for (int value : values(n)) ++counts[value];
    map<int, vector<int>, greater<int>> buckets;
    for (auto [value, frequency] : counts) buckets[frequency].push_back(value);
    vector<int> result;
    for (const auto& [frequency, group] : buckets) {
        for (int value : group) {
            if (static_cast<int>(result.size()) == k) break;
            result.push_back(value);
        }
        if (static_cast<int>(result.size()) == k) break;
    }
    emit(result);
#elif PROBLEM == 71 || PROBLEM == 72 || PROBLEM == 75
    int n = read(); vector<long long> answers;
#if PROBLEM == 71
    Trie trie;
    for (int i = 0; i < n; ++i) {
        auto command = read<string>(), word = read<string>();
        if (command == "INSERT") trie.insert(word);
        else answers.push_back(command == "SEARCH" ? trie.search(word) : trie.startsWith(word));
    }
#elif PROBLEM == 72
    WordDictionary dictionary;
    for (int i = 0; i < n; ++i) {
        auto command = read<string>(), word = read<string>();
        if (command == "ADD") dictionary.addWord(word);
        else answers.push_back(dictionary.search(word));
    }
#else
    MedianFinder median;
    for (int i = 0; i < n; ++i) {
        if (read<string>() == "ADD") median.addNum(read());
        else answers.push_back(llround(2 * median.findMedian()));
    }
#endif
    emit(answers);
#else
#error Missing stdin/stdout adapter
#endif
}

int main() {
    ios::sync_with_stdio(false);
    cin.tie(nullptr);
    try {
        solve();
        if (cin >> ws && !cin.eof()) throw runtime_error("unconsumed input");
        cout << '\n';
    } catch (const exception& error) {
        cerr << error.what() << '\n';
        return EXIT_FAILURE;
    }
}
