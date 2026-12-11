#!/usr/bin/env bash
# Prepare task-generation inputs for a feature.
#
# Prepares the task-generation inputs consumed by /speckit.tasks.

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
      # Help wins over unknown-argument validation to match the other variants.
      printf 'Usage: setup-tasks.sh [--json] [--help]\n'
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

if [[ ! -f "$IMPL_PLAN" ]]; then
  printf 'ERROR: plan.md not found in %s\n' "$FEATURE_DIR" >&2
  printf 'Run %s first to create the implementation plan.\n' "$(format_speckit_command speckit.plan "$REPO_ROOT")" >&2
  exit 1
fi

if [[ ! -f "$FEATURE_SPEC" ]]; then
  printf 'ERROR: spec.md not found in %s\n' "$FEATURE_DIR" >&2
  printf 'Run %s first to create the feature structure.\n' "$(format_speckit_command speckit.specify "$REPO_ROOT")" >&2
  exit 1
fi

docs=()
[[ -e "$RESEARCH" ]] && docs+=('research.md')
[[ -e "$DATA_MODEL" ]] && docs+=('data-model.md')
if [[ -d "$CONTRACTS_DIR" ]] && [[ -n "$(ls -A "$CONTRACTS_DIR" 2>/dev/null | head -n 1)" ]]; then
  docs+=('contracts/')
fi
[[ -e "$QUICKSTART" ]] && docs+=('quickstart.md')

tasks_template="$(resolve_template 'tasks-template' "$REPO_ROOT" || true)"
if ! capture_into tasks_template_content resolve_template_content 'tasks-template' "$REPO_ROOT"; then
  printf 'ERROR: Could not resolve required tasks-template from the template override stack for %s\n' "$REPO_ROOT" >&2
  printf "Template 'tasks-template' was not found in any supported location (overrides, presets, extensions, or shared core). Add an override at .specify/templates/overrides/tasks-template.md, or run 'specify init' / reinstall shared infra to restore the core .specify/templates/tasks-template.md template.\n" >&2
  exit 1
fi

if [[ -n "$tasks_template" && -f "$tasks_template" ]]; then
  tasks_template="$(cd "$(dirname "$tasks_template")" && pwd -P)/$(basename "$tasks_template")"
else
  tasks_template=''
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
    printf '],"TASKS_TEMPLATE":"%s","TASKS_TEMPLATE_CONTENT":"%s"}' \
      "$(json_escape_string "$tasks_template")" \
      "$(json_escape_string "$tasks_template_content")"
  } | to_ascii_json
  printf '\n'
else
  printf 'FEATURE_DIR: %s\n' "$FEATURE_DIR"
  if [[ -n "$tasks_template" ]]; then
    printf 'TASKS_TEMPLATE: %s\n' "$tasks_template"
  else
    printf 'TASKS_TEMPLATE: not found\n'
  fi
  printf 'AVAILABLE_DOCS:\n'
  check_file "$RESEARCH" 'research.md' || true
  check_file "$DATA_MODEL" 'data-model.md' || true
  check_dir "$CONTRACTS_DIR" 'contracts/' || true
  check_file "$QUICKSTART" 'quickstart.md' || true
fi