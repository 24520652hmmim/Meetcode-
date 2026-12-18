"""Build deterministic judge fixtures. The seed importer uploads the resulting byte files."""

import argparse
import json
from collections import Counter, deque
from concurrent.futures import ThreadPoolExecutor, as_completed
from itertools import combinations, groupby
from math import comb, prod
from pathlib import Path
from random import Random
import re
import sys
from tempfile import TemporaryDirectory

import reference

CASES = 100
SEED_VERSION = 1


def line(values):
    return " ".join(map(str, values))


def counted(values):
    return line([len(values), *values])


def flat(rows):
    return [value for row in rows for value in row]


def word(rng, length, alphabet="abcd"):
    return "".join(rng.choices(alphabet, k=length))


def array_case(number, rng, n, stress):
    values = [rng.randint(-10, 10) for _ in range(n)]
    if number == 1:
        size = n * 2000 if stress else n
        values = rng.sample(range(1, size * 4), size - 2) + [-501, -999]
        return line([size, -1500, *values]), f"{size - 2} {size - 1}"
    if number == 2:
        values = [rng.randrange(1000) for _ in range(n * 800)] if stress else [abs(x) for x in values]
        lowest, best = values[0], 0
        for price in values:
            best = max(best, price - lowest)
            lowest = min(lowest, price)
        return counted(values), str(best)
    if number == 3:
        if stress:
            values = rng.sample(range(n * 1200), n * 800)
            if n % 2:
                values[-1] = values[0]
        else:
            values = [rng.randrange(n + 3) for _ in range(n)]
        return counted(values), str(int(len(values) != len(set(values))))
    if number == 4:
        values = [rng.choice([-2, -1, 0, 1, 2]) for _ in range(n)]
        if stress:
            values = [rng.choice([-1, 1]) for _ in range(n * 160)]
        left = 1
        result = []
        for value in values:
            result.append(left)
            left *= value
        right = 1
        for index in reversed(range(len(values))):
            result[index] *= right
            right *= values[index]
        return counted(values), line(result)
    if number == 5:
        if stress:
            values *= 1200
        best = current = values[0]
        for value in values[1:]:
            current = max(value, current + value)
            best = max(best, current)
        return counted(values), str(best)
    if number == 6:
        if stress:
            values = [rng.choice([-3, -2, 0, 1, 2, 3]) for _ in range(n)] + [0]
            values *= 300
        low = high = best = values[0]
        for value in values[1:]:
            low, high = min(value, low * value, high * value), max(value, low * value, high * value)
            best = max(best, high)
        return counted(values), str(best)
    if number in (7, 8):
        size = n * 1000 if stress else n
        values = sorted(rng.sample(range(-3 * size, 3 * size), size))
        start = rng.randrange(size)
        values = values[start:] + values[:start]
        if number == 7:
            return counted(values), str(min(values))
        target = rng.choice([rng.choice(values), size * 9])
        return line([size, target, *values]), str(values.index(target) if target in values else -1)
    if number == 9:
        if stress:
            # A large distinct positive region and a negative block exercise pruning without quadratic output.
            values = rng.sample(range(50, 50 + n * 130), n * 80) + values
        counts = Counter(values)
        unique = sorted(counts)
        result = []
        for i, a in enumerate(unique):
            if a > 0:
                break
            for b in unique[i:]:
                c = -a - b
                if c < b:
                    break
                needed = Counter((a, b, c))
                if all(counts[value] >= count for value, count in needed.items()):
                    result.append((a, b, c))
        return line([len(values), *values]), line([len(result), *flat(result)])
    heights = [abs(value) for value in values]
    if stress:
        heights = rng.choices(range(1000), k=n * 1400)
    left, right, best = 0, len(heights) - 1, 0
    while left < right:
        best = max(best, (right - left) * min(heights[left], heights[right]))
        if heights[left] <= heights[right]:
            left += 1
        else:
            right -= 1
    return counted(heights), str(best)


def number_case(number, rng, n, stress):
    if number == 11:
        a, b = (rng.randint(-(1 << 31), (1 << 31) - 1) for _ in range(2))
        return line([a, b]), str((a + b + (1 << 31)) % (1 << 32) - (1 << 31))
    if number in (12, 15):
        value = rng.getrandbits(32)
        answer = value.bit_count() if number == 12 else int(f"{value:032b}"[::-1], 2)
        return str(value), str(answer)
    if number == 13:
        value = rng.randrange(500, 3000) if stress else rng.randrange(500)
        return str(value), line(i.bit_count() for i in range(value + 1))
    size = n * 1300 if stress else n
    missing = rng.randrange(size + 1)
    values = [value for value in range(size + 1) if value != missing]
    rng.shuffle(values)
    return counted(values), str(missing)


def dp_case(number, rng, n, stress):
    if number == 17:
        coins = rng.sample(range(1, 70), n)
        target = rng.randrange(250) + (7000 if stress else 0)
        dp = [0] + [target + 1] * target
        for amount in range(1, target + 1):
            dp[amount] = min((dp[amount - coin] + 1 for coin in coins if coin <= amount), default=target+1)
        return line([n, target, *coins]), str(dp[-1] if dp[-1] <= target else -1)
    if number == 18:
        from bisect import bisect_left
        values = rng.choices(range(-1000, 1001), k=n * (1000 if stress else 1))
        tails = []
        for value in values:
            index = bisect_left(tails, value)
            if index == len(tails):
                tails.append(value)
            else:
                tails[index] = value
        return counted(values), str(len(tails))
    if number == 19:
        a, b = word(rng, n * (40 if stress else 1)), word(rng, n + (360 if stress else 0))
        dp = [0] * (len(b) + 1)
        for char in a:
            prior = dp[:]
            for i, other in enumerate(b, 1):
                dp[i] = prior[i-1] + 1 if char == other else max(prior[i], dp[i-1])
        return line([a, b]), str(dp[-1])
    if number == 20:
        words = sorted({word(rng, rng.randint(1, 6)) for _ in range(n)})
        value = "".join(rng.choices(words, k=n * (200 if stress else 1))) + rng.choice(["", "z"])
        ok = [True] + [False] * len(value)
        for index in range(1, len(ok)):
            ok[index] = any(index >= len(w) and ok[index-len(w)] and value.endswith(w, 0, index) for w in words)
        return line([value, len(words), *words]), str(int(ok[-1]))
    if number == 21:
        target = rng.randrange(24) + (45 if stress else 0)
        values = rng.sample(range(3 if stress else 1, 30), n)
        dp = [1] + [0] * target
        for amount in range(1, len(dp)):
            dp[amount] = sum(dp[amount - value] for value in values if value <= amount)
        return line([n, target, *values]), str(dp[-1])
    if number in (22, 23):
        def rob(values):
            prior, best = 0, 0
            for value in values:
                prior, best = best, max(prior + value, best)
            return best
        values = rng.choices(range(20), k=n * (1000 if stress else 1))
        result = rob(values) if number == 22 or len(values) == 1 else max(rob(values[:-1]), rob(values[1:]))
        return counted(values), str(result)
    if number == 24:
        digits = word(rng, n * (150 if stress else 1), "03456789" if stress else "0123456789")
        prev, current = 0, 1
        for index, digit in enumerate(digits):
            one = current if digit != "0" else 0
            two = prev if index and 10 <= int(digits[index-1:index+1]) <= 26 else 0
            prev, current = current, one + two
        return digits, str(current)
    if number == 25:
        a, b = rng.randrange(1, 24), rng.randrange(1, 25)
        if stress:
            a, b = rng.randrange(24, 34), rng.randrange(25, 34)
        return line([a, b]), str(comb(a + b - 2, a - 1))
    values = rng.choices(range(6), k=n * (2500 if stress else 1))
    if stress and n % 2:
        values[-9:] = [0] * 9
    far = 0
    for index, value in enumerate(values):
        if index > far:
            break
        far = max(far, index + value)
    return counted(values), str(int(far >= len(values) - 1))


def graph_case(number, rng, n, stress):
    if number in (29, 30):
        rows, cols = (n * (8 if stress else 1), rng.randrange(2, 9) * (10 if stress else 1))
        matrix = [rng.choices(range(10 if number == 29 else 2), k=cols) for _ in range(rows)]
        def flood(starts, uphill):
            reached = set(starts)
            queue = deque(reached)
            while queue:
                r, c = queue.popleft()
                for rr, cc in ((r+1,c), (r-1,c), (r,c+1), (r,c-1)):
                    if not (0 <= rr < rows and 0 <= cc < cols) or (rr, cc) in reached:
                        continue
                    if (matrix[rr][cc] >= matrix[r][c] if uphill else matrix[rr][cc] == 1):
                        reached.add((rr, cc))
                        queue.append((rr, cc))
            return reached
        if number == 29:
            pacific = flood([(0,c) for c in range(cols)] + [(r,0) for r in range(rows)], True)
            atlantic = flood([(rows-1,c) for c in range(cols)] + [(r,cols-1) for r in range(rows)], True)
            both = sorted(pacific & atlantic)
            return line([rows, cols, *flat(matrix)]), line([len(both), *flat(both)])
        seen, count = set(), 0
        for r, row in enumerate(matrix):
            for c, value in enumerate(row):
                if value and (r,c) not in seen:
                    count += 1
                    seen.update(flood([(r,c)], False))
        return line([rows, cols, *("".join(map(str, row)) for row in matrix)]), str(count)
    if number == 31:
        values = rng.choices(range(-n * 10, n * 10), k=n * (1000 if stress else 1))
        seen = set(values)
        best = 0
        for first in seen:
            if first - 1 not in seen:
                current = first
                while current in seen:
                    current += 1
                best = max(best, current - first)
        return counted(values), str(best)
    if number == 32:
        from heapq import heapify, heappop, heappush
        alphabet = list("abcdefghij")
        rng.shuffle(alphabet)
        order = {key: index for index, key in enumerate(alphabet)}
        words = [word(rng, rng.randint(1, 8), alphabet) for _ in range(n * (125 if stress else 1))]
        words.sort(key=lambda item: [order[char] for char in item])
        if rng.random() < 0.35:
            rng.shuffle(words)
        letters = set("".join(words))
        edges = {char: set() for char in letters}
        for first, second in zip(words, words[1:]):
            for a, b in zip(first, second):
                if a != b:
                    edges[a].add(b)
                    break
            else:
                if len(first) > len(second):
                    return counted(words), "INVALID"
        counts = Counter(char for neighbors in edges.values() for char in neighbors)
        queue = [char for char in letters if not counts[char]]
        heapify(queue)
        output = []
        while queue:
            char = heappop(queue)
            output.append(char)
            for other in edges[char]:
                counts[other] -= 1
                if not counts[other]:
                    heappush(queue, other)
        return counted(words), "".join(output) if len(output) == len(letters) else "INVALID"
    size = n * (250 if stress else 1)
    edges = set()
    if rng.random() < 0.55:
        edges.update((rng.randrange(i), i) for i in range(1, size))
    else:
        for _ in range(n * (350 if stress else 1)):
            a, b = sorted(rng.sample(range(size), 2))
            edges.add((a,b))
    if number == 28:
        # These edges are initially a DAG because each edge goes from smaller prerequisite to larger course.
        if rng.random() < 0.45 and edges:
            a, b = min(edges)
            edges.add((b,a))
        incoming = [0] * size
        successors = [[] for _ in range(size)]
        for a,b in edges:
            successors[a].append(b)
            incoming[b] += 1
        queue = deque(i for i, degree in enumerate(incoming) if degree == 0)
        visited = 0
        while queue:
            visited += 1
            for child in successors[queue.popleft()]:
                incoming[child] -= 1
                if incoming[child] == 0:
                    queue.append(child)
        return line([size, len(edges), *flat((b,a) for a,b in sorted(edges))]), str(int(visited == size))
    parent = list(range(size))
    def root(i):
        while parent[i] != i:
            parent[i] = parent[parent[i]]
            i = parent[i]
        return i
    for a,b in edges:
        parent[root(a)] = root(b)
    components = len({root(i) for i in range(size)})
    if number == 27:
        matched = {i for i in range(size) if root(i) == root(0)}
        edges1 = [(a+1,b+1) for a,b in sorted(edges)]
        cloned = [(a+1,b+1) for a,b in sorted(edges) if a in matched]
        return line([size, len(edges1), *flat(edges1)]), line(i+1 for i in sorted(matched)) + "\n" + (line(flat(cloned)) or "NONE")
    answer = int(components == 1 and len(edges) == size-1) if number == 33 else components
    return line([size,len(edges),*flat(sorted(edges))]), str(answer)


def interval_case(number, rng, n, stress):
    size = n * (500 if stress else 1)
    if number == 35:
        intervals = [(3*i - 4, 3*i - 3) for i in range(size)]
        new_start = rng.randrange(-8, 3*size)
        new_end = new_start + rng.randrange(12)
        input_values = line([size,*flat(intervals),new_start,new_end])
        intervals.append((new_start,new_end))
    else:
        intervals = []
        for _ in range(size):
            start = rng.randrange(-size, size * 3)
            intervals.append((start, start + rng.randrange(1, 25)))
        input_values = line([size,*flat(intervals)])
    if number in (35, 36):
        output = []
        for start,end in sorted(intervals):
            if output and start <= output[-1][1]:
                old_start, old_end = output[-1]
                output[-1] = old_start, max(old_end, end)
            else:
                output.append((start,end))
        return input_values, line(flat(output))
    if number == 37:
        end, taken = None, 0
        for start, finish in sorted(intervals, key=lambda entry: entry[1]):
            if end is None or start >= end:
                end, taken = finish, taken + 1
        return input_values, str(size - taken)
    if number == 38:
        ordered = sorted(intervals)
        return input_values, str(int(all(a[1] <= b[0] for a, b in zip(ordered, ordered[1:]))))
    events = sorted([(start, 1) for start, _ in intervals] + [(end, -1) for _, end in intervals])
    active = best = 0
    for _, delta in events:
        active += delta
        best = max(best, active)
    return input_values, str(best)


def list_case(number, rng, n, stress):
    n *= 1000 if stress else 1
    values = rng.choices(range(-100, 101), k=n)
    if number == 40:
        return counted(values), line(reversed(values))
    if number == 41:
        tail = rng.choice([-1, rng.randrange(n)])
        return line([n, tail, *values]), str(int(tail >= 0))
    if number == 42:
        other = rng.choices(range(-100,101), k=rng.randrange(0, n+1))
        return line([n, len(other), *sorted(values), *sorted(other)]), line(sorted(values + other))
    if number == 43:
        groups = [sorted(rng.choices(range(-100,101), k=rng.randrange(0, n//2 + 1))) for _ in range(16 if stress else rng.randrange(2,8))]
        return line([len(groups),*flat([len(group),*group] for group in groups)]), line(sorted(flat(groups))) or "NONE"
    if number == 44:
        kth = rng.randrange(1,n+1)
        index = n-kth
        return line([n,kth,*values]), line(values[:index] + values[index+1:]) or "NONE"
    result = [values[index] for i in range(n) for index in [i//2 if i % 2 == 0 else n-1-i//2]]
    return counted(values), line(result)


def word_paths(board, target):
    rows, cols = len(board), len(board[0])
    def search(r, c, index, used):
        if not (0 <= r < rows and 0 <= c < cols) or (r,c) in used or board[r][c] != target[index]:
            return False
        if index == len(target)-1:
            return True
        used.add((r,c))
        found = any(search(rr, cc, index+1, used) for rr, cc in ((r-1,c),(r+1,c),(r,c-1),(r,c+1)))
        used.remove((r,c))
        return found
    return any(search(r,c,0,set()) for r in range(rows) for c in range(cols))


def matrix_case(number, rng, n, stress):
    rows, cols = n * (8 if stress else 1), n * (8 if stress else 1) if number == 48 else rng.randrange(2,11)
    if number == 49:
        cols = min(cols, 12)
        board = [word(rng, cols) for _ in range(rows)]
        target = word(rng, rng.randrange(1, 9))
        return line([rows,cols,*board,target]), str(int(word_paths(board,target)))
    matrix = [rng.choices(range(-20,21), k=cols) for _ in range(rows)]
    input_values = line([rows,*flat(matrix)]) if number == 48 else line([rows,cols,*flat(matrix)])
    if number == 46:
        row_zero = {i for i,row in enumerate(matrix) if 0 in row}
        col_zero = {j for j,col in enumerate(zip(*matrix)) if 0 in col}
        answer = (0 if i in row_zero or j in col_zero else value for i,row in enumerate(matrix) for j,value in enumerate(row))
    elif number == 48:
        answer = flat(zip(*reversed(matrix)))
    else:
        answer = []
        todo = matrix
        while todo:
            answer.extend(todo[0])
            todo = list(zip(*todo[1:]))[::-1]
    return input_values, line(answer)


def string_case(number, rng, n, stress):
    a = word(rng, n * (500 if stress and number < 56 else 1))
    b = word(rng, rng.randrange(1, 9))
    if number == 50:
        seen, start, best = {}, 0, 0
        for index, char in enumerate(a):
            start = max(start, seen.get(char, -1) + 1)
            seen[char] = index
            best = max(best, index-start+1)
        return a, str(best)
    if number == 51:
        budget = rng.randrange(0, n+1)
        a = a.upper()
        counts = Counter()
        left = best = 0
        for right, char in enumerate(a):
            counts[char] += 1
            while right-left+1-max(counts.values()) > budget:
                counts[a[left]] -= 1
                left += 1
            best = max(best, right-left+1)
        return line([a,budget]), str(best)
    if number == 52:
        required, seen = Counter(b), Counter()
        start, best = 0, None
        for end, char in enumerate(a):
            seen[char] += 1
            while all(seen[c] >= quantity for c, quantity in required.items()):
                if best is None or end-start+1 < len(best):
                    best = a[start:end+1]
                seen[a[start]] -= 1
                start += 1
        return line([a,b]), best or "NONE"
    if number == 53:
        if rng.random() < .55:
            b = "".join(rng.sample(a, len(a)))
        return line([a,b]), str(int(Counter(a) == Counter(b)))
    if number == 54:
        words = [word(rng, rng.randrange(1,10)) for _ in range(n * (200 if stress else 1))]
        words += ["".join(rng.sample(w, len(w))) for w in words[:n//2]]
        grouped = [sorted(items) for _,items in groupby(sorted(words,key=sorted),key=sorted)]
        return counted(words), "\n".join(line(group) for group in sorted(grouped))
    if number == 55:
        pairs = dict(zip(")]}", "([{"))
        sequence = word(rng,n * (500 if stress else 1),"()[]{}")
        if rng.random() < .5:
            opens = word(rng, n * (250 if stress else 1), "([{")
            closes = dict(zip("([{", ")]}"))
            sequence = opens + "".join(closes[c] for c in reversed(opens)) + rng.choice(["","()","[","})"])
        stack, valid = [], True
        for char in sequence:
            if char in pairs:
                if not stack or stack.pop() != pairs[char]:
                    valid = False
                    break
            else:
                stack.append(char)
        return sequence, str(int(valid and not stack))
    if number == 56:
        text = word(rng,n*(1000 if stress else 1),"aAbB1!? ")
        if rng.random() < .5:
            text += "!" + text[::-1]
        clean = "".join(c.lower() for c in text if c.isalnum())
        return text, str(int(clean == clean[::-1]))
    if number in (57,58):
        if stress:
            a = word(rng, n*30, rng.choice(["aaaab","ab","a"]))
        best_start, best_len, count = 0, 1, 0
        for center in range(len(a)):
            for end in (center, center+1):
                left,right = center,end
                while left >= 0 and right < len(a) and a[left] == a[right]:
                    count += 1
                    length = right-left+1
                    if length > best_len or (length == best_len and left < best_start):
                        best_start,best_len = left,length
                    left -= 1
                    right += 1
        return a, a[best_start:best_start+best_len] if number == 57 else str(count)
    words = [word(rng,rng.randrange(1,16),"abcd :0123") for _ in range(n * (100 if stress else 1))]
    encoded = "".join(f"{len(w)}:{w}" for w in words)
    if rng.random() < .5:
        return "\n".join(["ENCODE",str(len(words)),*words]), encoded
    return "DECODE\n" + encoded, "\n".join(words)


def random_tree(rng, values):
    if not values:
        return None
    index = rng.randrange(len(values))
    return values[index], random_tree(rng, values[:index]), random_tree(rng, values[index+1:])


def level_tokens(tree):
    todo, output = deque([tree]), []
    while todo:
        node = todo.popleft()
        if node is None:
            output.append("null")
        else:
            value,left,right = node
            output.append(str(value))
            todo.extend((left,right))
    while output and output[-1] == "null":
        output.pop()
    return output


def preorder(tree, with_null=False):
    if tree is None:
        return ["null"] if with_null else []
    value,left,right = tree
    return [str(value),*preorder(left,with_null),*preorder(right,with_null)]


def inorder(tree):
    if tree is None:
        return []
    value,left,right = tree
    return [*inorder(left),value,*inorder(right)]


def tree_case(number, rng, n, stress):
    size = n * (55 if stress else 1)
    values = rng.sample(range(-6000,6000), size)
    if number in (68,69,70):
        values.sort()
    tree = random_tree(rng,values)
    source = counted(level_tokens(tree))
    def mirror(node):
        if node is None:
            return None
        value,left,right = node
        return value,mirror(right),mirror(left)
    def depth(node):
        return 0 if node is None else 1+max(depth(node[1]),depth(node[2]))
    if number == 60:
        return source,str(depth(tree))
    if number == 61:
        other = rng.choice([tree,mirror(tree),random_tree(rng,values)])
        return source+" "+counted(level_tokens(other)),str(int(tree == other))
    if number == 62:
        return source,line(level_tokens(mirror(tree)))
    if number == 63:
        best = min(values)
        def gain(node):
            nonlocal best
            if node is None:
                return 0
            value,left,right = node
            a,b = gain(left),gain(right)
            best = max(best,value+a+b)
            return max(0,value+max(a,b))
        gain(tree)
        return source,str(best)
    if number == 64:
        nodes = [tree]
        levels = []
        while nodes:
            levels.append(line(node[0] for node in nodes))
            nodes = [child for node in nodes for child in node[1:] if child is not None]
        return source,"\n".join(levels)
    if number == 65:
        serialized = preorder(tree,True)
        if rng.random() < .5:
            return "SERIALIZE "+source,line(serialized)
        return "DESERIALIZE "+counted(serialized),line(level_tokens(tree))
    if number == 66:
        other = tree
        if rng.random() < .5:
            while other and rng.random() < .8:
                other = rng.choice(other[1:])
        else:
            other = random_tree(rng,values[:n//2])
        def contains(node):
            return node == other or (node is not None and (contains(node[1]) or contains(node[2])))
        return source+" "+counted(level_tokens(other)),str(int(other is None or contains(tree)))
    if number == 67:
        return line([size,*preorder(tree),*inorder(tree)]),line(level_tokens(tree))
    if number == 68:
        if rng.random() < .5:
            tree = mirror(tree)
        ordered = inorder(tree)
        return counted(level_tokens(tree)),str(int(ordered == sorted(ordered)))
    if number == 69:
        k = rng.randrange(1,size+1)
        tokens = level_tokens(tree)
        return line([len(tokens),k,*tokens]),str(values[k-1])
    p,q = sorted(rng.sample(values,2))
    ancestor = tree
    while p > ancestor[0] or q < ancestor[0]:
        ancestor = ancestor[2] if p > ancestor[0] else ancestor[1]
    tokens = level_tokens(tree)
    return line([len(tokens),p,q,*tokens]),str(ancestor[0])


def query_case(number, rng, n, stress):
    if number in (71,72):
        added, commands, output = set(), [], []
        for _ in range(n * (160 if stress else 1)):
            target = rng.choice(sorted(added)) if added and rng.random() < .4 else word(rng,rng.randrange(1,10))
            if rng.random() < .48:
                commands.append(("INSERT" if number == 71 else "ADD",target))
                added.add(target)
            elif number == 71 and rng.random() < .5:
                prefix = target[:rng.randrange(1,len(target)+1)]
                commands.append(("PREFIX",prefix))
                output.append(int(any(w.startswith(prefix) for w in added)))
            else:
                if number == 72 and rng.random() < .7:
                    target = "".join(rng.choice([char,"."]) for char in target)
                commands.append(("SEARCH",target))
                output.append(int(any(len(w) == len(target) and all(c == "." or c == a for c,a in zip(target,w)) for w in added)))
        return line([len(commands),*flat(commands)]),line(output) or "NONE"
    if number == 73:
        rows, cols = (rng.randrange(3,10),rng.randrange(3,10)) if stress else (rng.randrange(2,6),rng.randrange(2,6))
        board = [word(rng,cols) for _ in range(rows)]
        words = [word(rng,rng.randrange(1,9)) for _ in range(n*(35 if stress else 1))]
        found = sorted(w for w in set(words) if word_paths(board,w))
        return line([rows,cols,*board,len(words),*words]),line(found) or "NONE"
    if number == 74:
        values = rng.choices(range(-n, n+1),k=n*(900 if stress else 1))
        frequency = Counter(values)
        count = rng.randrange(1,len(frequency)+1)
        ordered = sorted(frequency,key=lambda key:(-frequency[key],key))
        return line([len(values),count,*values]),line(ordered[:count])
    from bisect import insort
    values, operations, answers = [], [], []
    for _ in range(n * (360 if stress else 3)):
        if not values or rng.random() < .63:
            value = rng.randrange(-10000,10001)
            insort(values,value)
            operations.extend(("ADD", value))
        else:
            operations.append("MEDIAN")
            answers.append(values[len(values)//2]+values[(len(values)-1)//2])
    return line([len(values)+len(answers),*operations]),line(answers) or "NONE"


def slug(title):
    return "blind75-" + re.sub("[^a-z0-9]+", "-", title.lower()).strip("-")


def generate(number, rng, n, stress):
    if number <= 10:
        return array_case(number,rng,n,stress)
    if number <= 15:
        return number_case(number,rng,n,stress)
    if number <= 26:
        return dp_case(number,rng,n,stress)
    if number <= 34:
        return graph_case(number,rng,n,stress)
    if number <= 39:
        return interval_case(number,rng,n,stress)
    if number <= 45:
        return list_case(number,rng,n,stress)
    if number <= 49:
        return matrix_case(number,rng,n,stress)
    if number <= 59:
        return string_case(number,rng,n,stress)
    if number <= 70:
        return tree_case(number,rng,n,stress)
    return query_case(number,rng,n,stress)



def crosscheck(number, input_text, answer):
    """Check small cases against independent exhaustive definitions for selected oracles."""
    if number in (1, 5, 6, 9, 10):
        header, *values = map(int, input_text.split())
        if number == 1:
            target, *values = values
            if header > 24:
                return
            pairs = [line((i,j)) for i,j in combinations(range(header),2) if values[i]+values[j] == target]
            expected = pairs[0] if len(pairs) == 1 else None
        elif header > 24:
            return
        elif number in (5,6):
            score = sum if number == 5 else prod
            expected = str(max(score(values[i:j]) for i in range(header) for j in range(i+1,header+1)))
        elif number == 9:
            triples = sorted({tuple(sorted(triple)) for triple in combinations(values,3) if sum(triple) == 0})
            expected = line([len(triples),*flat(triples)])
        else:
            expected = str(max((j-i)*min(values[i],values[j]) for i,j in combinations(range(header),2)))
    elif number in (50,51,52,57,58):
        text, *args = input_text.split()
        if len(text) > 24:
            return
        substrings = [text[i:j] for i in range(len(text)) for j in range(i+1,len(text)+1)]
        if number == 50:
            expected = str(max(len(part) for part in substrings if len(set(part)) == len(part)))
        elif number == 51:
            expected = str(max(len(part) for part in substrings if len(part)-max(Counter(part).values()) <= int(args[0])))
        elif number == 52:
            expected = min((part for part in substrings if not (Counter(args[0])-Counter(part))),key=len,default="NONE")
        else:
            palindromes = [part for part in substrings if part == part[::-1]]
            expected = max(palindromes,key=len) if number == 57 else str(len(palindromes))
    else:
        return
    if expected != answer:
        raise ValueError(f"oracle disagreement for catalog entry {number}")


def fixtures(number, fields):
    # Keep the original first three case positions for an existing seed's draft.
    cases = [(fields[i].replace(r"\n", "\n"), fields[i+1].replace(r"\n", "\n")) for i in (4,6,8)]
    used = {input_text for input_text, _ in cases}
    rng = Random(f"meetcode-blind75-{SEED_VERSION}-{slug(fields[2])}")

    if number == 16:
        a,b = 1,1
        answers = []
        for _ in range(101):
            answers.append(a)
            a,b = b,a+b
        variants = [100,99,98,*rng.sample(range(98),98)]
        cases.extend((str(n),str(answers[n])) for n in variants if str(n) not in used)
        return cases[:CASES]

    attempts = 0
    while len(cases) < CASES:
        n = rng.randrange(8,17) if len(cases) < 9 else rng.randrange(2,19)
        input_text, answer = generate(number, rng, n, len(cases) < 9)
        attempts += 1
        if attempts > 4000:
            raise ValueError(f"not enough distinct cases for {fields[2]}")
        if input_text in used:
            continue
        used.add(input_text)
        cases.append((input_text,answer))
    return cases


CONSTRAINTS = [
    "2 <= n <= 40000. Values and target fit in signed 32-bit arithmetic.",
    "1 <= n <= 20000. Prices are nonnegative integers.",
    "1 <= n <= 20000. Values are signed integers.",
    "2 <= n <= 5000. Products in the answer fit in signed 64-bit arithmetic.",
    "1 <= n <= 22000. Input values are signed 32-bit integers.",
    "1 <= n <= 5500. Every contiguous product fits in signed 64-bit arithmetic.",
    "1 <= n <= 20000. Values are distinct.",
    "1 <= n <= 20000. Array values are distinct.",
    "0 <= n <= 1500. The output has at most 20000 triples.",
    "1 <= n <= 24000. Heights are nonnegative integers.",
    "Both operands are in the signed 32-bit integer range.",
    "The input is in the unsigned 32-bit integer range.",
    "0 <= n <= 3000.",
    "1 <= n <= 22000. The n values are distinct and in [0,n].",
    "The input is in the unsigned 32-bit integer range.",
    "0 <= n <= 100. Print the exact result, including values larger than signed 64-bit.",
    "1 <= n <= 20. The target is between 0 and 7500.",
    "1 <= n <= 18000.",
    "Each string has length between 1 and 650.",
    "Dictionary entries have length at most 32. The input word is at most 20000 characters.",
    "1 <= n <= 20. The target is between 0 and 75. The answer fits in signed 64-bit.",
    "1 <= n <= 18000. Values are nonnegative.",
    "1 <= n <= 18000. Values are nonnegative.",
    "The digit string has length from 1 to 2500. The answer fits in signed 64-bit.",
    "Rows and columns are each between 1 and 33.",
    "1 <= n <= 42000. Jump limits are nonnegative.",
    "1 <= n <= 4500. Up to 6000 distinct edges. No self-loops.",
    "1 <= n <= 4500. Up to 6500 prerequisite pairs.",
    "1 <= rows, columns <= 130. Heights are nonnegative integers.",
    "1 <= rows, columns <= 130.",
    "0 <= n <= 18000.",
    "1 <= n <= 2100. Words contain 1 to 32 lowercase letters.",
    "1 <= n <= 4500. Up to 6000 distinct edges. No self-loops.",
    "1 <= n <= 4500. Up to 6000 distinct edges. No self-loops.",
    "0 <= n <= 8200. Input endpoints are ordered and the existing intervals are disjoint.",
    "0 <= n <= 8200. Each start is at most its end.",
    "0 <= n <= 8200. Each start precedes its end.",
    "0 <= n <= 8200. Each start precedes its end.",
    "0 <= n <= 8200. Each start precedes its end.",
    "0 <= n <= 16500.",
    "1 <= n <= 16500. The tail index is -1 or in [0,n-1].",
    "Each list has at most 16500 nodes.",
    "At most 32 lists and 140000 values across all lists.",
    "1 <= k <= n <= 16500.",
    "0 <= n <= 16500.",
    "Both dimensions are positive, with at most 20000 matrix cells.",
    "Both dimensions are positive, with at most 20000 matrix cells.",
    "1 <= n <= 130.",
    "Up to 1920 board cells. Query word length is 1 to 12.",
    "The token contains 1 to 8500 ASCII characters.",
    "The word contains 1 to 8500 uppercase letters, and k is nonnegative.",
    "Source and target are nonempty. Source length is at most 8500 and target length at most 32.",
    "Each word contains 1 to 8500 lowercase letters.",
    "0 <= n <= 3300. Each word has at most 32 letters.",
    "The input token contains 1 to 8500 bracket characters.",
    "The input line contains at most 33001 ASCII characters.",
    "The token contains 1 to 500 characters.",
    "The token contains 1 to 500 characters.",
    "At most 1700 strings. Each string contains at most 64 ASCII characters without line breaks.",
    "At most 1000 non-null nodes.",
    "At most 1000 non-null nodes per tree.",
    "At most 1000 non-null nodes.",
    "Between 1 and 1000 non-null nodes.",
    "At most 1000 non-null nodes.",
    "At most 1000 non-null nodes in the source tree.",
    "At most 1000 non-null nodes per tree.",
    "0 <= n <= 1000. Tree keys are unique.",
    "At most 1000 non-null nodes.",
    "At most 1000 non-null nodes and k is a valid one-based index.",
    "At most 1000 non-null nodes. Both requested keys occur.",
    "Up to 2600 operations. Each word has at most 32 characters.",
    "Up to 2600 operations. Each token has at most 32 characters.",
    "Up to 100 board cells and 600 dictionary words. Each word has at most 12 characters.",
    "1 <= n <= 15000. k does not exceed the number of distinct values.",
    "Up to 5800 operations. MEDIAN is only queried after an ADD.",
]


def generate_artifacts(number, fields, repo, build_dir):
    slug_value = slug(fields[2])
    command = reference.build(repo, build_dir / slug_value, number)
    cases = fixtures(number, fields)
    if len(cases) != CASES or len({input_text for input_text, _ in cases}) != CASES:
        raise ValueError("unexpected case count or duplicate input")

    artifacts = {}
    for position, (input_text, expected) in enumerate(cases):
        label = f"{slug_value} case {position:03}"
        answer = reference.answer(command, input_text, label)
        if answer != expected:
            raise ValueError(f"{label}: reference output disagrees with the MeetCode oracle")
        crosscheck(number, input_text, answer)
        for extension, value in (("in", input_text), ("out", answer)):
            data = (value + "\n").encode("utf-8")
            if len(data) > 1_048_576:
                raise ValueError("artifact exceeds Problem Service limit")
            artifacts[f"{position:03}.{extension}"] = data
    if sum(map(len, artifacts.values())) > 33_554_432:
        raise ValueError("version exceeds Problem Service byte limit")
    artifacts["settings.json"] = json.dumps({
        "constraints": CONSTRAINTS[number - 1],
        "timeLimitMs": {"EASY": 1500, "MEDIUM": 2000, "HARD": 3000}[fields[0]],
    }).encode("utf-8")
    return artifacts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dsa-repo", type=Path, required=True, help="local DSA git checkout")
    parser.add_argument("--output", type=Path, help="write case files under this directory")
    selection = parser.add_mutually_exclusive_group()
    selection.add_argument("--problem", action="append", help="generate a MeetCode slug (repeatable)")
    selection.add_argument("--available", action="store_true", help="select only entries with DSA adapters")
    args = parser.parse_args()

    catalog = Path(__file__).with_name("problems.psv")
    rows = [line.split("|") for line in catalog.read_text().splitlines() if not line.startswith("#")]
    import hashlib
    entries = {slug(row[2]): (index, row) for index, row in enumerate(rows, 1)}
    if hashlib.sha256("\n".join(entries).encode()).hexdigest() != EXPECTED_ORDER:
        parser.error("unexpected Blind 75 catalog order")
    if args.problem:
        unknown = set(args.problem) - entries.keys()
        if unknown:
            parser.error("unknown problems: " + ", ".join(sorted(unknown)))
        entries = {name: entries[name] for name in args.problem}
    missing = [name for name, (index, _) in entries.items() if index not in reference.REFERENCES]
    if args.available:
        entries = {name: item for name, item in entries.items() if name not in missing}
        print(f"Excluded problems without DSA references: {', '.join(missing)}", flush=True)
    elif unavailable := [name for name, (index, _) in entries.items()
                         if index not in reference.REFERENCES and index not in reference.LOCAL_REFERENCES]:
        parser.error("missing references for " + ", ".join(unavailable))

    repo = args.dsa_repo.resolve()
    reference.check_checkout(repo)
    generated = {}
    failed = []
    with TemporaryDirectory(prefix="meetcode-blind75-reference-") as directory:
        with ThreadPoolExecutor(max_workers=4) as executor:
            jobs = {
                executor.submit(generate_artifacts, number, fields, repo, Path(directory)): name
                for name, (number, fields) in entries.items()
            }
            for job in as_completed(jobs):
                name = jobs[job]
                try:
                    generated[name] = job.result()
                except (ValueError, OSError, IndexError) as error:
                    failed.append(name)
                    print(f"{name}: {error}", file=sys.stderr, flush=True)
                else:
                    print(f"{name}: {CASES} cases agree with the reference", flush=True)
    if failed:
        parser.exit(1, "No artifacts written. Failed for: " + ", ".join(sorted(failed)) + "\n")

    if args.output:
        for name, artifacts in generated.items():
            directory = args.output / name
            directory.mkdir(parents=True, exist_ok=True)
            for filename, data in artifacts.items():
                (directory / filename).write_bytes(data)
    print(f"Generated {len(generated)} × {CASES} cases, including one public case per problem.")


EXPECTED_ORDER = "9b49087355da839e64ffb085b1795df1ce51fe0059e6114625c6a24bf5f97753"


if __name__ == "__main__":
    main()
