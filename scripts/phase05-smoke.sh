#!/usr/bin/env bash
set -eo pipefail
[[ ${MEETCODE_PHASE05_LOCAL_SMOKE:-} == yes ]] || {
    echo 'Set MEETCODE_PHASE05_LOCAL_SMOKE=yes for a local project-owned stack' >&2
    exit 1
}
source "$(dirname "${BASH_SOURCE[0]}")/smoke-http.sh"

gateway="http://127.0.0.1:${GATEWAY_PORT:-8080}"
admin=${MEETCODE_SMOKE_ADMIN_TOKEN:?Local admin token required}
user=${MEETCODE_SMOKE_USER_TOKEN:?Local user token required}
unset MEETCODE_SMOKE_ADMIN_TOKEN MEETCODE_SMOKE_USER_TOKEN
smoke_port "${GATEWAY_PORT:-8080}"
cat > "$smoke_dir/python" <<'PROGRAM'
import sys
print(sum(map(int, sys.stdin.read().split())))
PROGRAM
cat > "$smoke_dir/cpp" <<'PROGRAM'
#include <iostream>
int main() {
    long long a, b;
    std::cin >> a >> b;
    std::cout << a + b << '\n';
}
PROGRAM
cat > "$smoke_dir/java" <<'PROGRAM'
import java.util.Scanner;
public class Main {
    public static void main(String[] args) {
        Scanner in = new Scanner(System.in);
        System.out.println(in.nextLong() + in.nextLong());
    }
}
PROGRAM
printf 'print(5)\n' > "$smoke_dir/wrong"
body="$smoke_dir/body"

call() {
    local method=$1 path=$2 token=$3 expected=$4
    shift 4
    smoke_auth "$token"
    smoke_request "$method" "$gateway$path" "$expected" -H "@$auth_header" "$@"
    jq -e '.success == true and .data != null' "$response" >/dev/null || die "Unsuccessful envelope for $path"
}

attach_case() {
    local visibility=$1
    printf '%s\n' "$2" > "$smoke_dir/input"
    printf '%s\n' "$3" > "$smoke_dir/output"
    call POST "$problem/test-cases" "$admin" 201 -H "If-Match: \"$revision\"" \
        --form-string "visibility=$visibility" \
        --form "inputFile=@$smoke_dir/input;type=application/octet-stream" \
        --form "expectedOutputFile=@$smoke_dir/output;type=application/octet-stream"
    revision=$(jq -er '.data.draftRevision | numbers' "$response")
}

submit() {
    local language=$1 program=$2 verdict=$3 passed=$4 id deadline status
    jq -nc --arg problem "$problem_id" --arg language "$language" --rawfile program "$program" \
        '{problemId:$problem, language:$language, sourceCode:$program}' > "$body"
    call POST /api/v1/submissions "$user" 202 -H 'Content-Type: application/json' \
        -H "Idempotency-Key: $(smoke_uuid)" --data-binary "@$body"
    jq -e --argjson version "$version" '.data.problemVersion == $version' "$response" >/dev/null ||
        die 'Submission did not pin the published fixture version'
    id=$(jq -er '.data.submissionId | select(test("^[0-9a-f-]{36}$"))' "$response")
    deadline=$((SECONDS + 120))
    while (( SECONDS < deadline )); do
        call GET "/api/v1/submissions/$id" "$user" 200
        status=$(jq -er '.data.status' "$response")
        case "$status" in PENDING|QUEUED|RUNNING) sleep 1; continue ;; esac
        jq -e --arg verdict "$verdict" --argjson passed "$passed" '
            .data | .verdict == $verdict and .passedTestCases == $passed and .totalTestCases == 2
                and .executionTimeMs != null and (has("sourceCode") or has("caseResults") | not)
        ' "$response" >/dev/null || die "$language $id: wanted $verdict ($passed/2), received status $status or unexpected metadata"
        printf '%s: %s (%s/2)\n' "$language" "$verdict" "$passed"
        return
    done
    die "$language $id: timed out awaiting canonical result"
}

jq -nc --arg slug "phase05-add-$(openssl rand -hex 6)" \
    --rawfile python "$smoke_dir/python" --rawfile cpp "$smoke_dir/cpp" --rawfile java "$smoke_dir/java" '{
        slug:$slug, title:"Phase 05 addition fixture",
        statement:"Read two integers from standard input and print their sum.",
        difficulty:"EASY", skillIds:["math"], languages:["PYTHON","CPP","JAVA"],
        templates:{PYTHON:$python, CPP:$cpp, JAVA:$java},
        timeLimitMs:2000, memoryLimitMb:256, comparisonMode:"EXACT"
    }' > "$body"
call POST /api/v1/problems "$admin" 201 -H 'Content-Type: application/json' --data-binary "@$body"
problem_id=$(jq -er '.data.id | select(test("^[0-9a-f-]{36}$"))' "$response")
revision=$(jq -er '.data.draftRevision | numbers' "$response")
problem="/api/v1/problems/$problem_id"
attach_case PUBLIC '2 3' '5'
attach_case HIDDEN '-8 2' '-6'
call POST "$problem/publish" "$admin" 200 -H "If-Match: \"$revision\""
version=$(jq -er '.data.version | numbers' "$response")
printf 'Published local smoke fixture %s v%s\n' "$problem_id" "$version"
submit PYTHON "$smoke_dir/python" ACCEPTED 2
submit CPP "$smoke_dir/cpp" ACCEPTED 2
submit JAVA "$smoke_dir/java" ACCEPTED 2
submit PYTHON "$smoke_dir/wrong" WRONG_ANSWER 1
