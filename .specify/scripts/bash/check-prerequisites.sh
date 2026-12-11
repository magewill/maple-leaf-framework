#!/usr/bin/env bash
# Consolidated prerequisite checking script (bash).
#
# This script provides unified prerequisite checking for Spec-Driven
# Development workflow, shared by every /speckit.* command.
#
# Usage: ./check-prerequisites.sh [OPTIONS]
#
# OPTIONS:
#   --json                 Output in JSON format
#   --require-spec         Require spec.md to exist (for analysis phase)
#   --require-tasks        Require tasks.md to exist (for implementation phase)
#   --include-tasks        Include tasks.md in AVAILABLE_DOCS list
#   --paths-only           Only output path variables (no validation)
#   --template NAME        Include composed template content in JSON output
#   -h, --help             Show help message

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
# shellcheck source=common.sh
. "$SCRIPT_DIR/common.sh"

JSON=0
REQUIRE_SPEC=0
REQUIRE_TASKS=0
INCLUDE_TASKS=0
PATHS_ONLY=0
TEMPLATE=''

print_help() {
  cat <<'EOF'
Usage: check-prerequisites.sh [OPTIONS]

Consolidated prerequisite checking for Spec-Driven Development workflow.

OPTIONS:
  --json                 Output in JSON format
  --require-spec         Require spec.md to exist (for analysis phase)
  --require-tasks        Require tasks.md to exist (for implementation phase)
  --include-tasks        Include tasks.md in AVAILABLE_DOCS list
  --paths-only           Only output path variables (no prerequisite validation)
  --template NAME        Include composed template content in JSON output
  -h, --help             Show this help message

EXAMPLES:
  # Check task prerequisites (plan.md required)
  ./check-prerequisites.sh --json

  # Check implementation prerequisites (plan.md + tasks.md required)
  ./check-prerequisites.sh --json --require-tasks --include-tasks

  # Get feature paths only (no validation)
  ./check-prerequisites.sh --paths-only
EOF
}

while (($# > 0)); do
  case "$1" in
    --json) JSON=1 ;;
    -Json) JSON=1 ;;
    --require-spec) REQUIRE_SPEC=1 ;;
    -RequireSpec) REQUIRE_SPEC=1 ;;
    --require-tasks) REQUIRE_TASKS=1 ;;
    -RequireTasks) REQUIRE_TASKS=1 ;;
    --include-tasks) INCLUDE_TASKS=1 ;;
    -IncludeTasks) INCLUDE_TASKS=1 ;;
    --paths-only) PATHS_ONLY=1 ;;
    -PathsOnly) PATHS_ONLY=1 ;;
    --template)
      shift
      TEMPLATE="${1:-}"
      ;;
    -Template)
      shift
      TEMPLATE="${1:-}"
      ;;
    -h | --help | -Help) print_help; exit 0 ;;
    *)
      printf 'ERROR: Unknown option %s\n' "$1" >&2
      exit 1
      ;;
  esac
  shift
done

# In --paths-only mode this is pure resolution, so opt out of the
# feature.json write side effect.
if [[ "$PATHS_ONLY" == "1" ]]; then
  if ! paths="$(get_feature_paths --no-persist)"; then
    exit 1
  fi
else
  if ! paths="$(get_feature_paths)"; then
    exit 1
  fi
fi
eval "$paths"

# Paths-only: emit the resolved paths and stop before any validation.
if [[ "$PATHS_ONLY" == "1" ]]; then
  if [[ "$JSON" == "1" ]]; then
    printf '{"REPO_ROOT":"%s","BRANCH":"%s","FEATURE_DIR":"%s","FEATURE_SPEC":"%s","IMPL_PLAN":"%s","TASKS":"%s"}' \
      "$(json_escape_string "$REPO_ROOT")" \
      "$(json_escape_string "$CURRENT_BRANCH")" \
      "$(json_escape_string "$FEATURE_DIR")" \
      "$(json_escape_string "$FEATURE_SPEC")" \
      "$(json_escape_string "$IMPL_PLAN")" \
      "$(json_escape_string "$TASKS")" | to_ascii_json
    printf '\n'
  else
    printf 'REPO_ROOT: %s\n' "$REPO_ROOT"
    printf 'BRANCH: %s\n' "$CURRENT_BRANCH"
    printf 'FEATURE_DIR: %s\n' "$FEATURE_DIR"
    printf 'FEATURE_SPEC: %s\n' "$FEATURE_SPEC"
    printf 'IMPL_PLAN: %s\n' "$IMPL_PLAN"
    printf 'TASKS: %s\n' "$TASKS"
  fi
  exit 0
fi

if [[ ! -d "$FEATURE_DIR" ]]; then
  printf 'ERROR: Feature directory not found: %s\n' "$FEATURE_DIR" >&2
  printf 'Run %s first to create the feature structure.\n' "$(format_speckit_command speckit.specify "$REPO_ROOT")" >&2
  exit 1
fi

if [[ ! -f "$IMPL_PLAN" ]]; then
  printf 'ERROR: plan.md not found in %s\n' "$FEATURE_DIR" >&2
  printf 'Run %s first to create the implementation plan.\n' "$(format_speckit_command speckit.plan "$REPO_ROOT")" >&2
  exit 1
fi

if [[ ! -s "$IMPL_PLAN" ]]; then
  printf 'ERROR: plan.md is empty in %s\n' "$FEATURE_DIR" >&2
  printf 'Populate it, or remove the empty file and rerun %s with a valid plan template.\n' \
    "$(format_speckit_command speckit.plan "$REPO_ROOT")" >&2
  exit 1
fi

if [[ "$REQUIRE_SPEC" == "1" && ! -f "$FEATURE_SPEC" ]]; then
  printf 'ERROR: spec.md not found in %s\n' "$FEATURE_DIR" >&2
  printf 'Run %s first to create the feature specification.\n' "$(format_speckit_command speckit.specify "$REPO_ROOT")" >&2
  exit 1
fi

if [[ "$REQUIRE_TASKS" == "1" && ! -f "$TASKS" ]]; then
  printf 'ERROR: tasks.md not found in %s\n' "$FEATURE_DIR" >&2
  printf 'Run %s first to create the task list.\n' "$(format_speckit_command speckit.tasks "$REPO_ROOT")" >&2
  exit 1
fi

# Build the available-documents list.
docs=()
[[ -e "$RESEARCH" ]] && docs+=('research.md')
[[ -e "$DATA_MODEL" ]] && docs+=('data-model.md')
if [[ -d "$CONTRACTS_DIR" ]] && [[ -n "$(ls -A "$CONTRACTS_DIR" 2>/dev/null | head -n 1)" ]]; then
  docs+=('contracts/')
fi
[[ -e "$QUICKSTART" ]] && docs+=('quickstart.md')
if [[ "$INCLUDE_TASKS" == "1" && -e "$TASKS" ]]; then
  docs+=('tasks.md')
fi

template_content=''
if [[ -n "$TEMPLATE" ]]; then
  if ! capture_into template_content resolve_template_content "$TEMPLATE" "$REPO_ROOT"; then
    printf 'ERROR: Could not resolve required %s from the template override stack for %s\n' \
      "$TEMPLATE" "$REPO_ROOT" >&2
    exit 1
  fi
fi

if [[ "$JSON" == "1" ]]; then
  {
    printf '{"FEATURE_DIR":"%s","AVAILABLE_DOCS":[' \
      "$(json_escape_string "$FEATURE_DIR")"
    first=1
    for doc in "${docs[@]:-}"; do
      [[ -n "$doc" ]] || continue
      [[ "$first" == "1" ]] || printf ','
      printf '"%s"' "$(json_escape_string "$doc")"
      first=0
    done
    printf ']'
    if [[ -n "$TEMPLATE" ]]; then
      printf ',"TEMPLATE_CONTENT":"%s"' "$(json_escape_string "$template_content")"
    fi
    printf '}'
  } | to_ascii_json
  printf '\n'
else
  printf 'FEATURE_DIR:%s\n' "$FEATURE_DIR"
  printf 'AVAILABLE_DOCS:\n'
  check_file "$RESEARCH" 'research.md' || true
  check_file "$DATA_MODEL" 'data-model.md' || true
  check_dir "$CONTRACTS_DIR" 'contracts/' || true
  check_file "$QUICKSTART" 'quickstart.md' || true
  if [[ "$INCLUDE_TASKS" == "1" ]]; then
    check_file "$TASKS" 'tasks.md' || true
  fi
fi