#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/smoke-http.sh"

catalog="$ROOT/seeds/blind75/problems.psv"
slug_for() {
    printf 'blind75-%s' "$(printf '%s' "$1" | LC_ALL=C tr '[:upper:]' '[:lower:]' | sed -E 's/[^a-z0-9]+/-/g; s/^-//; s/-$//')"
}

# Validate the checked-in catalog before making any writes.
awk -F '|' '
    /^#/ { next }
    NF != 10 || $1 !~ /^(EASY|MEDIUM|HARD)$/ || $2 !~ /^[a-z0-9-]+(,[a-z0-9-]+)*$/ {
        print "Invalid catalog entry at line " NR > "/dev/stderr"; exit 1
    }
    { for(i=1;i<=NF;i++) if ($i=="") { print "Empty field at line " NR > "/dev/stderr"; exit 1 }; count++ }
    END { if(count != 75) exit 1 }
' "$catalog" || die 'Blind 75 catalog validation failed'

while IFS='|' read -r difficulty skills title remainder; do
    [[ $difficulty != \#* ]] || continue
    slug_for "$title"
    printf '\n'
done < "$catalog" > "$smoke_dir/slugs"
[[ $(sort -u "$smoke_dir/slugs" | wc -l | tr -d '[:space:]') == 75 ]] || die 'Duplicate seed slug'

generator="$ROOT/seeds/blind75/generate.py"
available=false
selected=''
validate=false
templates_only=false
case ${1:-} in
    --validate) validate=true; shift ;;
    --templates-only) templates_only=true; shift ;;
esac
case ${1:-} in
    --available)
        [[ $# == 1 ]] || die 'Expected only --available'
        available=true
        ;;
    --problem)
        [[ $# == 2 ]] || die 'Expected one problem slug'
        selected=$2
        awk -v slug="$selected" '$0==slug { found=1 } END { exit !found }' "$smoke_dir/slugs" || die 'Unknown Blind 75 slug'
        ;;
    '')
        [[ $# == 0 ]] || die 'Expected a nonempty argument'
        ;;
    *)
        die 'Usage: seed-blind75.sh [--validate | --templates-only] [--available | --problem blind75-<slug>]'
        ;;
esac

if [[ $validate == true ]]; then
    dsa_repo="${MEETCODE_DSA_REPO:?Set MEETCODE_DSA_REPO to the local DSA git checkout}"
    generator_args=(--dsa-repo "$dsa_repo")
    if [[ $available == true ]]; then
        generator_args+=(--available)
    elif [[ -n $selected ]]; then
        generator_args+=(--problem "$selected")
    fi
    python3 "$generator" "${generator_args[@]}"
    exit 0
fi

cases_dir="$ROOT/seeds/blind75/cases"
while IFS= read -r slug; do
    [[ -z $selected || $slug == "$selected" ]] || continue
    [[ -f "$cases_dir/$slug/settings.json" ]] || die "Missing checked-in cases for $slug"
done < "$smoke_dir/slugs"

smoke_port "${GATEWAY_PORT:-8080}"
gateway="http://127.0.0.1:${GATEWAY_PORT:-8080}"
smoke_auth "${MEETCODE_SEED_ADMIN_TOKEN:?Supply a local admin access token}"
unset MEETCODE_SEED_ADMIN_TOKEN

call() {
    local method=$1 path=$2 status=$3
    shift 3
    smoke_request "$method" "$gateway$path" "$status" -H "@$auth_header" "$@" ||
        die "Seed interrupted at $method $path. Repeat with a valid token to resume."
    jq -e '.success == true and .data != null' "$response" >/dev/null ||
        die "Invalid API response for $path"
}

call GET /api/v1/skills 200
awk -F '|' '!/^#/ { print $2 }' "$catalog" | tr ',' '\n' | sort -u > "$smoke_dir/required-skills"
jq -er '.data[] | select(.active) | .id' "$response" | sort -u > "$smoke_dir/active-skills"
missing=$(comm -23 "$smoke_dir/required-skills" "$smoke_dir/active-skills")
[[ -z $missing ]] || die "Missing active skill IDs: $missing"

existing="$smoke_dir/existing"
: > "$existing"
page=0
while true; do
    call GET "/api/v1/admin/problems?page=$page&size=100" 200
    jq -c '.data.items[] | select(.slug | startswith("blind75-"))' "$response" >> "$existing"
    [[ $(jq -r '.data.hasNext' "$response") == true ]] || break
    page=$((page + 1))
done

cat > "$smoke_dir/python" <<'PY'
def main():
    # Read standard input and write the answer.
    pass

if __name__ == "__main__":
    main()
PY
cat > "$smoke_dir/cpp" <<'CPP'
#include <iostream>

int main() {
    std::ios::sync_with_stdio(false);
    std::cin.tie(nullptr);
    // Read standard input and write the answer.
    return 0;
}
CPP
cat > "$smoke_dir/java" <<'JAVA'
public class Main {
    public static void main(String[] args) throws Exception {
        // Read standard input and write the answer.
    }
}
JAVA

jq -n --rawfile python "$smoke_dir/python" --rawfile cpp "$smoke_dir/cpp" --rawfile java "$smoke_dir/java" \
    '{PYTHON:$python, CPP:$cpp, JAVA:$java}' > "$smoke_dir/legacy-templates"

uses_previous_starters() {
    local slug=$1 record=$2 language expected actual
    for language in PYTHON CPP JAVA; do
        expected=$(jq -er --arg slug "$slug" --arg language "$language" \
            '.[$slug][$language] // empty' "$ROOT/seeds/blind75/legacy-template-hashes.json") || return 1
        actual=$(jq -je --arg language "$language" '.draft.templates[$language] | strings' <<< "$record" | sha256)
        [[ $actual == "$expected" ]] || return 1
    done
}

attach_case() {
    local visibility=$1 fixture=$2
    call POST "$problem/test-cases" 201 -H "If-Match: \"$revision\"" \
        --form-string "visibility=$visibility" \
        --form "inputFile=@$fixture.in;type=application/octet-stream" \
        --form "expectedOutputFile=@$fixture.out;type=application/octet-stream"
    revision=$(jq -er '.data.draftRevision | numbers' "$response")
}

while IFS='|' read -r difficulty skills title statement remainder; do
    [[ $difficulty != \#* ]] || continue
    slug=$(slug_for "$title")
    [[ -z $selected || $slug == "$selected" ]] || continue
    [[ -f "$cases_dir/$slug/settings.json" ]] || continue
    record=$(jq -c --arg slug "$slug" 'select(.slug == $slug)' "$existing")
    if [[ $templates_only == true ]] && ! jq -e '
        (.status == "DRAFT" or .status == "PUBLISHED") and (.testCaseIds | type == "array" and length == 100)
    ' <<< "$record" >/dev/null; then
        printf 'Skip %s (no complete seed to update)\n' "$slug"
        continue
    fi

    body="$smoke_dir/body"
    jq -nc --arg slug "$slug" --arg title "$title" --arg difficulty "$difficulty" --arg skills "$skills" \
        --arg statement "$statement" --slurpfile settings "$cases_dir/$slug/settings.json" \
        '{
            slug:$slug, title:$title,
            statement:($statement + "\n\nRead from standard input and print to standard output. Values on a line are separated by one space unless specified."),
            constraints:$settings[0].constraints,
            difficulty:$difficulty, skillIds:($skills | split(",")),
            languages:["PYTHON","CPP","JAVA"], templates:{PYTHON:"",CPP:"",JAVA:""},
            timeLimitMs:$settings[0].timeLimitMs, memoryLimitMb:256, comparisonMode:"EXACT"
        }' > "$body"

    if [[ -n $record ]] && jq -e --slurpfile request "$body" '
        .status == "PUBLISHED" and (.testCaseIds | length) == 100 and .draftRevision == (.publishedVersion + 1)
        and .draft == ($request[0] | del(.slug))
    ' <<< "$record" >/dev/null; then
        printf 'Skip existing %s\n' "$slug"
        continue
    fi

    attached=0
    if [[ -n $record ]]; then
        needs_patch=false
        if ! jq -e --slurpfile request "$body" '(.status == "DRAFT" or .status == "PUBLISHED")
            and .draft == ($request[0] | del(.slug))
            and (.testCaseIds | type == "array" and length <= 100)' <<< "$record" >/dev/null; then
            if jq -e --slurpfile request "$body" --slurpfile legacy "$smoke_dir/legacy-templates" '
                (.status == "DRAFT" or .status == "PUBLISHED")
                and (.testCaseIds | type == "array" and length <= 100)
                and .draft == ($request[0] | del(.slug) | .templates = $legacy[0])
            ' <<< "$record" >/dev/null; then
                needs_patch=true
            elif jq -e --slurpfile request "$body" '
                (.status == "DRAFT" or .status == "PUBLISHED")
                and (.testCaseIds | type == "array" and length <= 100)
                and (.draft | del(.templates)) == ($request[0] | del(.slug, .templates))
            ' <<< "$record" >/dev/null && uses_previous_starters "$slug" "$record"; then
                needs_patch=true
            elif [[ $templates_only == false ]] && jq -e --arg slug "$slug" \
                --slurpfile request "$body" --slurpfile legacy "$smoke_dir/legacy-templates" '
                (.status == "DRAFT" or .status == "PUBLISHED")
                and (.draft.statement == $request[0].statement or ($slug == "blind75-climbing-stairs" and
                    .draft.statement == ("Read n, between 0 and 45. Print the number of ordered ways to reach step n using moves of one or two steps. Staying on step zero counts as one way.\n\nRead from standard input and print to standard output. Values on a line are separated by one space unless specified.")))
                and .draft.constraints == "Inputs follow the format in the statement. Unless specified otherwise, results fit in signed 64-bit arithmetic."
                and .draft.timeLimitMs == 2000
                and (.draft | del(.statement, .constraints, .timeLimitMs)) ==
                    ($request[0] | del(.slug, .statement, .constraints, .timeLimitMs) | .templates = $legacy[0])
                and (.testCaseIds | type == "array" and length <= 3)
            ' <<< "$record" >/dev/null; then
                needs_patch=true
            else
                die "Existing draft differs from the seed definition: $slug"
            fi
        fi
        attached=$(jq -er '.testCaseIds | length' <<< "$record")
    else
        needs_patch=false
        call POST /api/v1/problems 201 -H 'Content-Type: application/json' --data-binary "@$body"
        record=$(jq -ec '.data' "$response")
    fi

    id=$(jq -er '.id | select(test("^[0-9a-f-]{36}$"))' <<< "$record")
    problem="/api/v1/problems/$id"
    revision=$(jq -er '.draftRevision | numbers' <<< "$record")
    if [[ $needs_patch == true ]]; then
        jq '{statement, constraints, timeLimitMs, templates}' "$body" > "$smoke_dir/patch"
        call PATCH "$problem" 200 -H "If-Match: \"$revision\"" -H 'Content-Type: application/json' --data-binary "@$smoke_dir/patch"
        revision=$(jq -er '.data.draftRevision | numbers' "$response")
    fi
    for (( index=attached; index<100; index++ )); do
        printf -v fixture '%03d' "$index"
        visibility=HIDDEN
        if (( index == 0 )); then visibility=PUBLIC; fi
        attach_case "$visibility" "$cases_dir/$slug/$fixture"
    done
    call POST "$problem/publish" 200 -H "If-Match: \"$revision\""
    printf 'Published %s\n' "$slug"
done < "$catalog"
