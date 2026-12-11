#!/usr/bin/env bash
# Resolve a template through the override/preset/extension/core stack.
#
# Prints the composed template content or its resolved path.

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
# shellcheck source=common.sh
. "$SCRIPT_DIR/common.sh"

template_name=''
json=0

while (($# > 0)); do
  case "$1" in
    --json | -Json) json=1 ;;
    -h | --help | -Help)
      printf 'Usage: resolve-template.sh <template-name> [--json]\n'
      exit 0
      ;;
    -*)
      printf 'ERROR: Unknown option %s\n' "$1" >&2
      exit 1
      ;;
    *)
      if [[ -z "$template_name" ]]; then
        template_name="$1"
      fi
      ;;
  esac
  shift
done

if [[ -z "$template_name" ]]; then
  printf 'ERROR: Template name is required\n' >&2
  exit 1
fi

repo_root="$(get_repo_root)"

if ! capture_into template_content resolve_template_content "$template_name" "$repo_root"; then
  printf 'ERROR: Could not resolve required %s from the template override stack for %s\n' \
    "$template_name" "$repo_root" >&2
  exit 1
fi

if [[ "$json" == "1" ]]; then
  printf '{"TEMPLATE_NAME":"%s","TEMPLATE_CONTENT":"%s"}' \
    "$(json_escape_string "$template_name")" \
    "$(json_escape_string "$template_content")" | to_ascii_json
  printf '\n'
else
  printf '%s' "$template_content"
fi