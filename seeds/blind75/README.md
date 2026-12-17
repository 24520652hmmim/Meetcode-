# Blind 75 for MeetCode

This catalog follows the [Blind 75 list](https://devsunite.com/resources/dsa-sheets/blind-75) curated by [Yangshun Tay](https://www.techinterviewhandbook.org/grind75/about). MeetCode defines the statements and stdin/stdout contracts. Each problem has **100 distinct inputs**, with one public example and 99 hidden cases. Each published version keeps its exact inputs and expected outputs for later submissions.

Problems use stdin/stdout in Python, C++ and Java. For problems with multiple legal results, the statement specifies a canonical result, such as lexicographical order or earliest occurrence. Tree and linked-list tasks use text serialization. The judge compares exact output, including the final newline. The `Clone Graph` variant checks the reachable component's serialization.

## Regenerate cases from reference solutions

The checked-in [cases](cases/) directory contains 7,500 input/output pairs for 75 problems. Each problem has its own directory with numbered `000.in` and `000.out` files through case 099.

The generator requires Python 3.10+, a C++20 compiler with `unsigned __int128` support (Clang or GCC), and JDK 21 for Two Sum. Clone the [DSA repository](https://github.com/ngysytho/DSA) alongside MeetCode if you do not have it locally.

```bash
git clone https://github.com/ngysytho/DSA.git ../DSA
export MEETCODE_DSA_REPO="$(cd ../DSA && pwd)"
python3 seeds/blind75/generate.py --dsa-repo "$MEETCODE_DSA_REPO" \
  --output seeds/blind75/cases
```

If DSA is already checked out, use its current path in `MEETCODE_DSA_REPO`. The generator reads solution declarations from commit `dca850b0ef11a56b5ed5dadaec00a7bff3fefc6c` and compiles them locally. The commit only needs to exist in the local Git object database, so you can work on another DSA branch. It uses the fixed-seed inputs and checks the reference output byte for byte against the existing MeetCode oracle. Selected small cases are also checked by exhaustive enumeration. The exported `.out` files contain the reference output. Any mismatch, build failure, or timeout prevents the selected export from being written.

[reference.py](reference.py) lists the exact source and class for each supported problem. The wrappers handle input formats, type widths, canonical ordering, and a few upstream variants that require corrections for these inputs. Some problems reuse an equivalent algorithm from DSA, such as running maximum subarray on daily price changes for Best Time to Buy and Sell Stock.

Use `--problem blind75-two-sum` to generate one problem, or `--available` to generate only the 70 problems backed by the pinned DSA sources. Five problems use separate C++ reference implementations in [reference.cpp](reference.cpp) because the pinned DSA checkout lacks compatible solutions. They are Contains Duplicate, Product of Array Except Self, Sum of Two Integers, Combination Sum IV, and Top K Frequent Elements. The generator cross-checks their outputs against the existing MeetCode oracle.

## Import locally

Start the local stack and obtain an access token for an account with the `ADMIN` role. The normal import reads the checked-in case files and needs no DSA checkout or compiler. Run the following in Bash from the repository root.

```bash
read -rs -p 'MeetCode admin access token: ' MEETCODE_SEED_ADMIN_TOKEN
printf '\n'
MEETCODE_SEED_ADMIN_TOKEN="$MEETCODE_SEED_ADMIN_TOKEN" ./scripts/seed-blind75.sh
unset MEETCODE_SEED_ADMIN_TOKEN
```

The importer targets port `8080` on loopback unless `GATEWAY_PORT` is set. It stores the files in MinIO through the Admin API. Use `--problem blind75-two-sum` for a single problem. Completed versions are skipped, and matching drafts resume from their existing case count. If the token expires, obtain a new one and repeat the same command. Run `MEETCODE_DSA_REPO=../DSA ./scripts/seed-blind75.sh --validate` to regenerate and compare answers offline.

## Editor and program format

The editor starts blank for the seed's three enabled languages. Write the full program, read from stdin and print the answer to stdout. Java submissions use `public class Main` with a `main` method, and C++ submissions define `int main()`. Follow the problem statement's output format and include the final newline.

Run the importer with `--templates-only` to clear recognized starter code from previously completed seed problems. The importer publishes a new immutable version with the existing case references. Older submissions continue using their original versions.

## Submissions and time limits

Enable the existing Evaluation worker to judge submissions. It compiles once where applicable, reads the tests pinned to the submitted problem version and runs cases with their stdin. Output is compared to the stored expected output. Fixed-size problems such as 32-bit bit counts use boundary and randomized values. Scalable problems include six larger generated cases before the bulk of the small cases.

The seed sets provisional per-case time limits of 1.5 seconds for Easy, 2 seconds for Medium and 3 seconds for Hard, with 256 MiB for each. These limits are initial settings, pending calibration with accepted reference solutions in the actual runners. A whole submission is also bounded by `EVALUATION_MAX_JOB_DURATION_MS`, which defaults to 180 seconds. It includes runner overhead for all executed cases. Live import, judge verification and runtime measurements require a running stack.
