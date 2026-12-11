#!/usr/bin/env bash
# Create a new feature directory (and spec.md) for Spec-Driven Development.
#
# Branch-name derivation and byte-accurate
# truncation are delegated to Python 3 when available; the ASCII-only fallback
# below covers environments without it.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
# shellcheck source=common.sh
. "$SCRIPT_DIR/common.sh"

MAX_BRANCH_LENGTH=244

JSON=0
ALLOW_EXISTING_BRANCH=0
DRY_RUN=0
SHORT_NAME=''
NUMBER=''
NUMBER_SET=0
USE_TIMESTAMP=0
declare -a description_parts=()

usage() {
  cat <<'EOF'
Usage: ./create-new-feature.sh [--json] [--dry-run] [--allow-existing-branch]
                               [--short-name <name>] [--number N] [--timestamp]
                               <feature description>

Options:
  --json                    Output in JSON format
  --dry-run                 Compute feature name and paths without creating directories or files
  --allow-existing-branch   Reuse an existing feature directory if it already exists
  --short-name <name>       Provide a custom short name (2-4 words) for the feature
  --number N                Prefer a feature number (auto-corrected if its specs prefix exists)
  --timestamp               Use timestamp prefix (YYYYMMDD-HHMMSS) instead of sequential numbering
  --help                    Show this help message

Examples:
  ./create-new-feature.sh 'Add user authentication system' --short-name 'user-auth'
  ./create-new-feature.sh 'Implement OAuth2 integration for API'
  ./create-new-feature.sh --timestamp --short-name 'user-auth' 'Add user authentication'
EOF
}

while (($# > 0)); do
  case "$1" in
    --json | -Json) JSON=1 ;;
    --dry-run | -DryRun) DRY_RUN=1 ;;
    --allow-existing-branch | -AllowExistingBranch) ALLOW_EXISTING_BRANCH=1 ;;
    --timestamp | -Timestamp) USE_TIMESTAMP=1 ;;
    --short-name | -ShortName)
      shift
      SHORT_NAME="${1:-}"
      ;;
    --number | -Number)
      shift
      NUMBER="${1:-}"
      NUMBER_SET=1
      ;;
    -h | --help | -Help) usage; exit 0 ;;
    --)
      shift
      while (($# > 0)); do
        description_parts+=("$1")
        shift
      done
      break
      ;;
    -)
      description_parts+=("$1")
      ;;
    -*)
      printf 'ERROR: Unknown option %s\n' "$1" >&2
      exit 1
      ;;
    *) description_parts+=("$1") ;;
  esac
  shift
done

if ((${#description_parts[@]} == 0)); then
  printf "ERROR: Usage: ./create-new-feature.sh [--json] [--dry-run] [--allow-existing-branch] [--short-name <name>] [--number N] [--timestamp] <feature description>\n" >&2
  exit 1
fi

feature_desc="$(printf '%s ' "${description_parts[@]}")"
feature_desc="${feature_desc% }"
if [[ -z "${feature_desc//[[:space:]]/}" ]]; then
  printf 'Error: Feature description cannot be empty or contain only whitespace\n' >&2
  exit 1
fi

# --- highest number / prefix checks ----------------------------------------

get_highest_number_from_specs() {
  local specs_dir="$1" highest=0
  [[ -d "$specs_dir" ]] || {
    printf '0\n'
    return 0
  }
  local name prefix
  while IFS= read -r name; do
    [[ -n "$name" ]] || continue
    # Sequential prefixes have >=3 digits; timestamp directories are skipped.
    if [[ ! "$name" =~ ^[0-9]{3,}- ]]; then
      continue
    fi
    if [[ "$name" =~ ^[0-9]{8}-[0-9]{6}- ]]; then
      continue
    fi
    prefix="${name%%-*}"
    prefix="${prefix#"${prefix%%[!0]*}"}"
    [[ -n "$prefix" ]] || prefix=0
    if ((10#$prefix > highest)); then
      highest=$((10#$prefix))
    fi
  done < <(find "$specs_dir" -mindepth 1 -maxdepth 1 -type d -printf '%f\n' 2>/dev/null)
  printf '%s\n' "$highest"
}

spec_prefix_in_use() {
  local specs_dir="$1" feature_num="$2"
  [[ -d "$specs_dir" ]] || return 1
  local name
  while IFS= read -r name; do
    case "$name" in
      "$feature_num"-*) return 0 ;;
    esac
  done < <(find "$specs_dir" -mindepth 1 -maxdepth 1 -type d -printf '%f\n' 2>/dev/null)
  return 1
}

# --- branch name derivation ------------------------------------------------

# Clean a name into lowercase words separated by <separator>, keeping Unicode
# letters and decimal digits. Prints the result.
to_unicode_words() {
  local name="$1" separator="$2"
  local py
  py="$(get_python3_command 2>/dev/null || true)"
  if [[ -n "$py" ]]; then
    "$py" - "$name" "$separator" <<'PY'
import sys
import unicodedata

name, separator = sys.argv[1], sys.argv[2]
out = []
for char in name:
    lowered = char.lower() if char.isascii() else char
    if lowered.isalpha() or unicodedata.category(lowered) == 'Nd':
        out.append(lowered)
    else:
        out.append(separator)
sys.stdout.write(''.join(out))
PY
    return 0
  fi
  # ASCII-only fallback: keep [A-Za-z0-9], map everything else to the separator.
  printf '%s' "$name" | tr 'A-Z' 'a-z' | sed "s/[^a-z0-9]/$separator/g"
}

clean_branch_name() {
  local name="$1" cleaned
  cleaned="$(to_unicode_words "$name" '-')"
  printf '%s' "$cleaned" | sed -e 's/-\{2,\}/-/g' -e 's/^-//' -e 's/-$//'
}

branch_name_from_description() {
  local description="$1"
  local stop_words=' i a an the to for of in on at by with from is are was were be been being have has had do does did will would should could can may might must shall this that these those my your our their want need add get set '

  local cleaned word
  cleaned="$(to_unicode_words "$description" ' ')"

  local -a words=() meaningful=()
  # Split on whitespace without globbing.
  local IFS=$' \t\n'
  read -r -a words <<< "$cleaned"

  for word in "${words[@]:-}"; do
    [[ -n "$word" ]] || continue
    case "$stop_words" in
      *" $word "*) continue ;;
    esac
    if ((${#word} >= 3)) || [[ "$word" == *[!\ -~]* ]]; then
      meaningful+=("$word")
    elif [[ "$description" =~ (^|[^0-9A-Za-z_])$(printf '%s' "$word" | tr 'a-z' 'A-Z')([^0-9A-Za-z_]|$) ]]; then
      # Keep short words only when they appear uppercase in the original (acronyms).
      meaningful+=("$word")
    fi
  done

  if ((${#meaningful[@]} > 0)); then
    local max_words=3
    ((${#meaningful[@]} == 4)) && max_words=4
    local result='' i
    for ((i = 0; i < max_words && i < ${#meaningful[@]}; i++)); do
      result+="${meaningful[i]}-"
    done
    printf '%s\n' "${result%-}"
    return 0
  fi

  # Fallback: first three segments of the cleaned name.
  local fallback
  fallback="$(clean_branch_name "$description")"
  local -a segments=()
  read -r -a segments <<< "${fallback//-/' '}"
  local picked='' count=0
  for word in "${segments[@]:-}"; do
    [[ -n "$word" ]] || continue
    picked+="$word-"
    count=$((count + 1))
    ((count >= 3)) && break
  done
  printf '%s\n' "${picked%-}"
}

# Fit "<feature num>-<suffix>" into the 244-byte GitHub limit without splitting
# a UTF-8 sequence.
fit_branch_name() {
  local feature_num="$1" suffix="$2"
  local fitted="$feature_num-$suffix"
  local length
  length="$(printf '%s' "$fitted" | wc -c | tr -d ' ')"
  if ((length <= MAX_BRANCH_LENGTH)); then
    printf '%s\n' "$fitted"
    return 0
  fi

  local py
  py="$(get_python3_command 2>/dev/null || true)"
  if [[ -n "$py" ]]; then
    "$py" - "$feature_num" "$suffix" "$MAX_BRANCH_LENGTH" <<'PY'
import sys

feature_num, suffix, limit = sys.argv[1], sys.argv[2], int(sys.argv[3])
prefix = len(feature_num.encode('utf-8')) + 1
budget = limit - prefix
raw = suffix.encode('utf-8')[:budget]
while raw:
    try:
        text = raw.decode('utf-8')
        break
    except UnicodeDecodeError:
        raw = raw[:-1]
else:
    text = ''
print(f'{feature_num}-{text.rstrip("-")}')
PY
    return 0
  fi

  local budget=$((MAX_BRANCH_LENGTH - ${#feature_num} - 1))
  local truncated
  truncated="$(printf '%s' "$suffix" | cut -c "1-$budget")"
  printf '%s-%s\n' "$feature_num" "${truncated%-}"
}

# --- resolve paths ---------------------------------------------------------

repo_root="$(get_repo_root)"
cd "$repo_root"

specs_dir="$repo_root/specs"
if [[ "$DRY_RUN" != "1" ]]; then
  mkdir -p "$specs_dir"
fi

if [[ -n "$SHORT_NAME" ]]; then
  branch_suffix="$(clean_branch_name "$SHORT_NAME")"
else
  branch_suffix="$(branch_name_from_description "$feature_desc")"
fi

if [[ -z "$branch_suffix" ]]; then
  printf '[specify] Warning: Feature name is empty after removing unsupported characters. Use --short-name with letters or digits (for example, user-auth).\n' >&2
fi

# Treat an explicit empty string as omitted.
if [[ "$NUMBER_SET" == "1" && -z "$NUMBER" ]]; then
  NUMBER_SET=0
fi

if [[ "$USE_TIMESTAMP" == "1" && "$NUMBER_SET" == "1" ]]; then
  printf '[specify] Warning: --number is ignored when --timestamp is used\n' >&2
  NUMBER=''
  NUMBER_SET=0
fi

if [[ "$USE_TIMESTAMP" == "1" ]]; then
  feature_num="$(date +%Y%m%d-%H%M%S)"
  branch_name="$feature_num-$branch_suffix"
else
  resolved_number=0
  if [[ "$NUMBER_SET" != "1" ]]; then
    highest="$(get_highest_number_from_specs "$specs_dir")"
    resolved_number=$((highest + 1))
  elif [[ ! "$NUMBER" =~ ^[0-9]+$ ]]; then
    printf "Error: --number must be an unsigned integer, got '%s'\n" "$NUMBER" >&2
    exit 1
  else
    resolved_number=$((10#$NUMBER))
  fi

  feature_num="$(printf '%03d' "$resolved_number")"

  # An explicit number is a preference: bump when its prefix is already taken.
  spec_conflict=0
  if [[ "$NUMBER_SET" == "1" && -d "$specs_dir" ]]; then
    requested_branch_name="$(fit_branch_name "$feature_num" "$branch_suffix")"
    requested_dir="$specs_dir/$requested_branch_name"
    if [[ "$ALLOW_EXISTING_BRANCH" != "1" || ! -d "$requested_dir" ]]; then
      if spec_prefix_in_use "$specs_dir" "$feature_num"; then
        spec_conflict=1
      fi
    fi
  fi

  if [[ "$spec_conflict" == "1" ]]; then
    requested_num="$feature_num"
    resolved_number="$(get_highest_number_from_specs "$specs_dir")"
    while :; do
      resolved_number=$((resolved_number + 1))
      feature_num="$(printf '%03d' "$resolved_number")"
      spec_prefix_in_use "$specs_dir" "$feature_num" || break
    done
    printf '[specify] Warning: --number %s conflicts with an existing spec directory; using %s instead\n' \
      "$requested_num" "$feature_num" >&2
  fi
fi

original_branch_name="$feature_num-$branch_suffix"
branch_name="$(fit_branch_name "$feature_num" "$branch_suffix")"
if [[ "$branch_name" != "$original_branch_name" ]]; then
  printf "[specify] Warning: Branch name exceeded GitHub's 244-byte limit\n" >&2
  printf '[specify] Original: %s (%s bytes)\n' \
    "$original_branch_name" "$(printf '%s' "$original_branch_name" | wc -c | tr -d ' ')" >&2
  printf '[specify] Truncated to: %s (%s bytes)\n' \
    "$branch_name" "$(printf '%s' "$branch_name" | wc -c | tr -d ' ')" >&2
fi

feature_dir="$specs_dir/$branch_name"
spec_file="$feature_dir/spec.md"

feature_assignment=''
directory_assignment=''

if [[ "$DRY_RUN" != "1" ]]; then
  if [[ -d "$feature_dir" && "$ALLOW_EXISTING_BRANCH" != "1" ]]; then
    if [[ "$USE_TIMESTAMP" == "1" ]]; then
      printf "Error: Feature directory '%s' already exists. Rerun to get a new timestamp or use a different --short-name.\n" "$feature_dir" >&2
    else
      printf "Error: Feature directory '%s' already exists. Please use a different feature name or specify a different number with --number.\n" "$feature_dir" >&2
    fi
    exit 1
  fi

  needs_spec=1
  [[ -f "$spec_file" ]] && needs_spec=0

  content=''
  if [[ "$needs_spec" == "1" ]]; then
    content="$(resolve_template_content 'spec-template' "$repo_root" || true)"
  fi

  mkdir -p "$feature_dir"

  if [[ "$needs_spec" == "1" ]]; then
    if [[ -n "$content" ]]; then
      today="$(date +%Y-%m-%d)"
      content="${content//\[DATE\]/$today}"
      printf '%s' "$content" > "$spec_file"
    else
      printf 'Warning: Spec template not found; created empty spec file\n' >&2
      : > "$spec_file"
    fi
  fi

  # Persist to .specify/feature.json unless the orchestrator opted out.
  case "${SPECIFY_FEATURE_NO_PERSIST:-}" in
    1 | true) ;;
    *) save_feature_json "$repo_root" "$feature_dir" ;;
  esac

  escaped_branch="$(printf '%s' "$branch_name" | sed "s/'/'\\\\''/g")"
  escaped_dir="$(printf '%s' "$feature_dir" | sed "s/'/'\\\\''/g")"
  feature_assignment="export SPECIFY_FEATURE='$escaped_branch'"
  directory_assignment="export SPECIFY_FEATURE_DIRECTORY='$escaped_dir'"
  printf '# To persist: %s\n' "$feature_assignment" >&2
  printf '#              %s\n' "$directory_assignment" >&2
fi

if [[ "$JSON" == "1" ]]; then
  {
    printf '{"BRANCH_NAME":"%s","SPEC_FILE":"%s","FEATURE_NUM":"%s"' \
      "$(json_escape_string "$branch_name")" \
      "$(json_escape_string "$spec_file")" \
      "$(json_escape_string "$feature_num")"
    if [[ "$DRY_RUN" == "1" ]]; then
      printf ',"DRY_RUN":true'
    fi
    printf '}'
  } | to_ascii_json
  printf '\n'
else
  printf 'BRANCH_NAME: %s\n' "$branch_name"
  printf 'SPEC_FILE: %s\n' "$spec_file"
  printf 'FEATURE_NUM: %s\n' "$feature_num"
  if [[ "$DRY_RUN" != "1" ]]; then
    printf '# To persist in your shell: %s\n' "$feature_assignment"
    printf '#                           %s\n' "$directory_assignment"
  fi
fi