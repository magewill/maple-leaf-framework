#!/usr/bin/env bash
# Setup implementation plan for a feature.
#
# Creates the feature plan from the configured template.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
# shellcheck source=common.sh
. "$SCRIPT_DIR/common.sh"

JSON=0
declare -a remaining=()

while (($# > 0)); do
  case "$1" in
    --json | -Json) JSON=1 ;;
    -h | --help | -Help)
      printf 'Usage: ./setup-plan.sh [--json] [--help]\n'
      printf '  --json     Output results in JSON format\n'
      printf '  --help     Show this help message\n'
      exit 0
      ;;
    *)
      remaining+=("$1")
      ;;
  esac
  shift
done

if ((${#remaining[@]} > 0)); then
  printf "ERROR: Unknown option '%s'\n" "${remaining[0]}" >&2
  exit 1
fi

if ! paths="$(get_feature_paths --null)"; then
  printf 'ERROR: Failed to resolve feature paths\n' >&2
  exit 1
fi
eval "$paths"

mkdir -p "$FEATURE_DIR"

if [[ -f "$IMPL_PLAN" ]]; then
  if [[ "$JSON" == "1" ]]; then
    printf 'Plan already exists at %s, skipping template copy\n' "$IMPL_PLAN" >&2
  else
    printf 'Plan already exists at %s, skipping template copy\n' "$IMPL_PLAN"
  fi
else
  content=''
  if capture_into content resolve_template_content 'plan-template' "$REPO_ROOT"; then
    if [[ -z "$content" ]]; then
      printf 'ERROR: Plan template is empty; no new plan.md was created.\n' >&2
      printf 'Restore a valid plan template and rerun plan setup.\n' >&2
      exit 1
    fi
    # Fill the literal [DATE] placeholder with today's local date.
    today="$(date +%Y-%m-%d)"
    content="${content//\[DATE\]/$today}"
    printf '%s' "$content" > "$IMPL_PLAN"
    if [[ "$JSON" == "1" ]]; then
      printf 'Copied plan template to %s\n' "$IMPL_PLAN" >&2
    else
      printf 'Copied plan template to %s\n' "$IMPL_PLAN"
    fi
  else
    printf 'ERROR: Plan template not found; no new plan.md was created.\n' >&2
    printf 'Restore a valid plan template and rerun plan setup.\n' >&2
    exit 1
  fi
fi

if [[ "$JSON" == "1" ]]; then
  printf '{"FEATURE_SPEC":"%s","IMPL_PLAN":"%s","FEATURE_DIR":"%s","BRANCH":"%s"}' \
    "$(json_escape_string "$FEATURE_SPEC")" \
    "$(json_escape_string "$IMPL_PLAN")" \
    "$(json_escape_string "$FEATURE_DIR")" \
    "$(json_escape_string "$CURRENT_BRANCH")" | to_ascii_json
  printf '\n'
else
  printf 'FEATURE_SPEC: %s\n' "$FEATURE_SPEC"
  printf 'IMPL_PLAN: %s\n' "$IMPL_PLAN"
  printf 'FEATURE_DIR: %s\n' "$FEATURE_DIR"
  printf 'BRANCH: %s\n' "$CURRENT_BRANCH"
fi