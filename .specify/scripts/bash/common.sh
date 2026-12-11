#!/usr/bin/env bash
# Common bash functions for the Spec Kit workflow scripts.
#
# Shared helpers: the same environment variables, resolution order, messages
# and exit codes are used by every script in this directory.

# ---------------------------------------------------------------------------
# Locating the project
# ---------------------------------------------------------------------------

# Find the repository root by searching upward for a .specify directory.
# Accepts an optional starting directory (defaults to the current directory).
# Prints nothing and returns 1 when no .specify directory is found.
find_specify_root() {
  local start="${1:-$PWD}"
  local current
  current="$(cd "$start" 2>/dev/null && pwd -P)" || return 1
  while true; do
    if [[ -d "$current/.specify" ]]; then
      printf '%s\n' "$current"
      return 0
    fi
    local parent
    parent="$(dirname "$current")"
    if [[ -z "$parent" || "$parent" == "$current" ]]; then
      return 1
    fi
    current="$parent"
  done
}

# Resolve an explicit SPECIFY_INIT_DIR project override (the directory that
# *contains* .specify/), for non-interactive / CI use -- e.g. running a Spec Kit
# command against a member project from a monorepo root without cd.
#
# Strict by design: the path must exist, must be a directory, and must contain
# .specify/ -- there is no silent fallback. Set SPECIFY_STRICT_NULL=1 to return
# 1 instead of exiting when validation fails.
resolve_specify_init_dir() {
  local init_dir="${SPECIFY_INIT_DIR:-}"
  local return_null="${SPECIFY_STRICT_NULL:-0}"

  # Normalize: relative paths resolve against the current directory.
  if [[ "$init_dir" != /* ]]; then
    init_dir="$PWD/$init_dir"
  fi

  local resolved
  resolved="$(cd "$init_dir" 2>/dev/null && pwd -P)" || resolved=""
  if [[ -z "$resolved" || ! -d "$resolved" ]]; then
    printf 'ERROR: SPECIFY_INIT_DIR does not point to an existing directory: %s\n' "${SPECIFY_INIT_DIR:-}" >&2
    [[ "$return_null" == "1" ]] && return 1
    exit 1
  fi

  # `cd ... && pwd -P` already drops any trailing separator, matching the
  # PowerShell resolver which trims it explicitly.
  if [[ ! -d "$resolved/.specify" ]]; then
    printf 'ERROR: SPECIFY_INIT_DIR is not a Spec Kit project (no .specify/ directory): %s\n' "$resolved" >&2
    [[ "$return_null" == "1" ]] && return 1
    exit 1
  fi

  printf '%s\n' "$resolved"
}

# Get the repository root, prioritizing the .specify marker so a parent
# repository is never picked when Spec Kit is initialized in a subdirectory.
get_repo_root() {
  # Explicit project override wins.
  if [[ -n "${SPECIFY_INIT_DIR:-}" ]]; then
    resolve_specify_init_dir
    return $?
  fi

  local specify_root
  if specify_root="$(find_specify_root)"; then
    printf '%s\n' "$specify_root"
    return 0
  fi

  # Final fallback to the script location (scripts/bash -> repo root).
  local script_dir
  script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
  cd "$script_dir/../../.." && pwd -P
}

# Feature name from explicit state only: SPECIFY_FEATURE, set by
# create-new-feature or the git extension. An empty value means "unknown".
get_current_branch() {
  printf '%s\n' "${SPECIFY_FEATURE:-}"
}

# ---------------------------------------------------------------------------
# JSON helpers
# ---------------------------------------------------------------------------

# Extract a top-level string value from a JSON file.
json_get_string() {
  local file="$1" key="$2"
  [[ -f "$file" ]] || return 1
  if command -v "$(get_python3_command)" >/dev/null 2>&1; then
    "$(get_python3_command)" - "$file" "$key" <<'PY'
import json
import sys

try:
    with open(sys.argv[1], encoding='utf-8') as handle:
        data = json.load(handle)
except Exception:
    sys.exit(1)
value = data.get(sys.argv[2]) if isinstance(data, dict) else None
if isinstance(value, str) and value:
    sys.stdout.write(value)
PY
    return $?
  fi
  sed -n "s/.*\"$key\"[[:space:]]*:[[:space:]]*\"\([^\"]*\)\".*/\1/p" "$file" | head -n 1
}

# Escape a string for embedding in a JSON string literal.
json_escape_string() {
  local value="$1"
  value="${value//\\/\\\\}"
  value="${value//\"/\\\"}"
  value="${value//$'\n'/\\n}"
  value="${value//$'\r'/\\r}"
  value="${value//$'\t'/\\t}"
  printf '%s' "$value"
}

# Rewrite a compact JSON document so non-ASCII characters become \uXXXX,
# so consumers always receive ASCII-safe JSON. Output stays valid JSON when
# Python 3 is unavailable; only the ASCII-escaping is skipped.
to_ascii_json() {
  local payload py payload_file script_file result=0
  payload="$(cat)"
  py="$(get_python3_command)"
  if [[ -n "$py" ]]; then
    # The script cannot come from stdin here: stdin carries the JSON payload.
    payload_file="$(mktemp)"
    script_file="$(mktemp)"
    printf '%s' "$payload" > "$payload_file"
    cat > "$script_file" <<'PY'
import json
import sys

with open(sys.argv[1], encoding='utf-8') as handle:
    text = handle.read()
try:
    data = json.loads(text)
except Exception:
    sys.stdout.write(text)
else:
    sys.stdout.write(json.dumps(data, ensure_ascii=True, separators=(',', ':')))
PY
    "$py" "$script_file" "$payload_file" || result=$?
    command rm -f "$payload_file" "$script_file" 2>/dev/null || true
    [[ "$result" == "0" ]] && return 0
  fi
  printf '%s' "$payload"
}

# ---------------------------------------------------------------------------
# Feature state persistence
# ---------------------------------------------------------------------------

# Persist a feature_directory value to .specify/feature.json.
# Writes only when the file is missing or the value differs from what is stored.
save_feature_json() {
  local repo_root="$1" feature_directory="$2"

  # Strip the repo root prefix when the value is absolute and under the repo.
  local prefix="$repo_root/"
  local cmp_dir="$feature_directory"
  if [[ ${#cmp_dir} -gt ${#prefix} && "${cmp_dir:0:${#prefix}}" == "$prefix" ]]; then
    cmp_dir="${feature_directory:${#prefix}}"
  fi

  local fj_path="$repo_root/.specify/feature.json"
  local existing=""
  if [[ -f "$fj_path" ]]; then
    existing="$(json_get_string "$fj_path" feature_directory 2>/dev/null || true)"
    if [[ "$existing" == "$cmp_dir" ]]; then
      return 0
    fi
  fi

  mkdir -p "$repo_root/.specify"
  printf '{"feature_directory":"%s"}' "$(json_escape_string "$cmp_dir")" > "$fj_path"
}

# ---------------------------------------------------------------------------
# Feature paths
# ---------------------------------------------------------------------------

# Populate the feature path variables for the caller:
#   eval "$(get_feature_paths)"
#
# Arguments: --no-persist   never write .specify/feature.json (read-only mode)
#            --null         return 1 instead of exiting on error
#
# Priority for the feature directory:
#   1. SPECIFY_FEATURE_DIRECTORY env var (explicit override)
#   2. .specify/feature.json "feature_directory" key
#   3. Error -- no feature context available
get_feature_paths() {
  local no_persist_flag=0
  local null_on_error=0
  local arg
  for arg in "$@"; do
    case "$arg" in
      --no-persist) no_persist_flag=1 ;;
      --null) null_on_error=1 ;;
    esac
  done

  # SPECIFY_FEATURE_NO_PERSIST is the environment-level equivalent of
  # --no-persist, letting an orchestrator guarantee that no script invocation
  # in the process tree writes .specify/feature.json.
  local no_persist="$no_persist_flag"
  case "${SPECIFY_FEATURE_NO_PERSIST:-}" in
    1|true) no_persist=1 ;;
  esac

  local repo_root
  if [[ "$null_on_error" == "1" ]]; then
    SPECIFY_STRICT_NULL=1
    repo_root="$(get_repo_root 2>/dev/null)" || return 1
    SPECIFY_STRICT_NULL=0
  else
    repo_root="$(get_repo_root)"
  fi
  [[ -n "$repo_root" ]] || return 1

  local current_branch
  current_branch="$(get_current_branch)"

  local feature_json="$repo_root/.specify/feature.json"
  local feature_dir=""

  if [[ -n "${SPECIFY_FEATURE_DIRECTORY:-}" ]]; then
    feature_dir="${SPECIFY_FEATURE_DIRECTORY}"
    # Normalize relative paths to absolute under the repo root.
    if [[ "$feature_dir" != /* ]]; then
      feature_dir="$repo_root/$feature_dir"
    fi
    if [[ "$no_persist" != "1" ]]; then
      save_feature_json "$repo_root" "${SPECIFY_FEATURE_DIRECTORY}"
    fi
  elif [[ -f "$feature_json" ]]; then
    feature_dir="$(json_get_string "$feature_json" feature_directory 2>/dev/null || true)"
    if [[ -z "$feature_dir" ]]; then
      printf 'ERROR: Feature directory not found. Set SPECIFY_FEATURE_DIRECTORY or ensure .specify/feature.json contains feature_directory.\n' >&2
      [[ "$null_on_error" == "1" ]] && return 1
      exit 1
    fi
    if [[ "$feature_dir" != /* ]]; then
      feature_dir="$repo_root/$feature_dir"
    fi
  else
    printf 'ERROR: Feature directory not found. Set SPECIFY_FEATURE_DIRECTORY or run the specify command to create .specify/feature.json.\n' >&2
    [[ "$null_on_error" == "1" ]] && return 1
    exit 1
  fi

  # When no branch context exists, fall back to the feature directory basename so
  # CURRENT_BRANCH is a usable identifier rather than an empty, misleading value.
  if [[ -z "$current_branch" ]]; then
    local trimmed="${feature_dir%/}"
    current_branch="$(basename "$trimmed")"
  fi

  printf 'REPO_ROOT=%s\n' "$(printf '%q' "$repo_root")"
  printf 'CURRENT_BRANCH=%s\n' "$(printf '%q' "$current_branch")"
  printf 'FEATURE_DIR=%s\n' "$(printf '%q' "$feature_dir")"
  printf 'FEATURE_SPEC=%s\n' "$(printf '%q' "$feature_dir/spec.md")"
  printf 'IMPL_PLAN=%s\n' "$(printf '%q' "$feature_dir/plan.md")"
  printf 'TASKS=%s\n' "$(printf '%q' "$feature_dir/tasks.md")"
  printf 'RESEARCH=%s\n' "$(printf '%q' "$feature_dir/research.md")"
  printf 'DATA_MODEL=%s\n' "$(printf '%q' "$feature_dir/data-model.md")"
  printf 'QUICKSTART=%s\n' "$(printf '%q' "$feature_dir/quickstart.md")"
  printf 'CONTRACTS_DIR=%s\n' "$(printf '%q' "$feature_dir/contracts")"
}

# ---------------------------------------------------------------------------
# Validation reporting
# ---------------------------------------------------------------------------

check_file() {
  local path="$1" description="$2"
  if [[ -f "$path" ]]; then
    printf '  [OK] %s\n' "$description"
    return 0
  fi
  printf '  [FAIL] %s\n' "$description"
  return 1
}

# A directory counts as non-empty when it holds any entry (files or
# subdirectories), so a directory whose only content is a nested directory is
# still reported as present.
check_dir() {
  local path="$1" description="$2"
  if [[ -d "$path" ]] && [[ -n "$(ls -A "$path" 2>/dev/null | head -n 1)" ]]; then
    printf '  [OK] %s\n' "$description"
    return 0
  fi
  printf '  [FAIL] %s\n' "$description"
  return 1
}

# ---------------------------------------------------------------------------
# Integration helpers
# ---------------------------------------------------------------------------

# Print the Python 3 command to use (empty when none is usable).
get_python3_command() {
  local override="${SPECKIT_PYTHON_EXECUTABLE:-${SPECKIT_PYTHON:-}}"
  if [[ -n "$override" ]] && command -v "$override" >/dev/null 2>&1; then
    if "$override" --version 2>&1 | grep -q 'Python 3' && "$override" -c 'import yaml' >/dev/null 2>&1; then
      printf '%s\n' "$override"
      return 0
    fi
  fi
  # Verify the candidate actually runs Python 3. A `python3` shim that only
  # exists on PATH (e.g. the Windows Store stub) must not be selected, because
  # every caller would then fail with a non-zero exit and no output.
  local candidate
  for candidate in python3 python; do
    if command -v "$candidate" >/dev/null 2>&1 &&
      "$candidate" -c 'import sys; sys.exit(0 if sys.version_info[0] == 3 else 1)' >/dev/null 2>&1; then
      printf '%s\n' "$candidate"
      return 0
    fi
  done
  return 1
}

# Normalize a priority: non-integers, booleans and values below 1 become 10.
get_normalized_priority() {
  local value="$1"
  if [[ ! "$value" =~ ^[+-]?[0-9]+$ ]]; then
    printf '10\n'
    return
  fi
  value="${value//_/}"
  if (( value >= 1 )); then
    printf '%s\n' "$value"
  else
    printf '10\n'
  fi
}

get_invoke_separator() {
  local repo_root="$1"
  local separator='.'
  local integration_json="$repo_root/.specify/integration.json"
  if [[ -f "$integration_json" ]]; then
    local key
    key="$(json_get_string "$integration_json" default_integration 2>/dev/null || true)"
    if [[ -z "$key" ]]; then
      key="$(json_get_string "$integration_json" integration 2>/dev/null || true)"
    fi
    if [[ -n "$key" ]]; then
      local py
      py="$(get_python3_command)"
      if [[ -n "$py" ]]; then
        separator="$("$py" - "$integration_json" "$key" <<'PY'
import json
import sys

try:
    with open(sys.argv[1], encoding='utf-8') as handle:
        data = json.load(handle)
except Exception:
    print('.')
    raise SystemExit(0)
settings = data.get('integration_settings') or {}
value = (settings.get(sys.argv[2]) or {}).get('invoke_separator')
print(value if value in ('.', '-') else '.')
PY
)"
      fi
    fi
  fi
  printf '%s\n' "$separator"
}

format_speckit_command() {
  local command_name="$1" repo_root="$2"
  local separator
  separator="$(get_invoke_separator "$repo_root")"
  local name="${command_name#/}"
  case "$name" in
    speckit.*|speckit-*) name="${name:8}" ;;
  esac
  name="${name//./$separator}"
  printf '/speckit%s%s\n' "$separator" "$name"
}

# ---------------------------------------------------------------------------
# Extension and template resolution
# ---------------------------------------------------------------------------

# Print extension ids ordered by (priority, id). Extensions registered in
# .specify/extensions/.registry come first; unregistered directories follow.
get_sorted_extension_ids() {
  local extensions_dir="$1"
  local registry_file="$extensions_dir/.registry"

  if [[ -e "$registry_file" || -L "$registry_file" ]]; then
    [[ -f "$registry_file" ]] || {
      printf 'Invalid extension registry %s: not a regular file\n' "$registry_file" >&2
      return 1
    }
    local py
    py="$(get_python3_command)"
    if [[ -z "$py" ]]; then
      printf 'Invalid extension registry %s: Python 3 is required to parse it\n' "$registry_file" >&2
      return 1
    fi
    "$py" - "$registry_file" "$extensions_dir" <<'PY'
import json
import os
import re
import sys

registry, extensions_dir = sys.argv[1], sys.argv[2]
try:
    with open(registry, encoding='utf-8') as handle:
        data = json.load(handle)
except Exception as exc:
    sys.stderr.write(f'Invalid extension registry {registry}: {exc}\n')
    raise SystemExit(1)
if not isinstance(data, dict):
    sys.stderr.write(f'Invalid extension registry {registry}: root must be a mapping\n')
    raise SystemExit(1)
extensions = data.get('extensions', {})
if not isinstance(extensions, dict):
    sys.stderr.write(f"Invalid extension registry {registry}: 'extensions' must be a mapping\n")
    raise SystemExit(1)

valid = re.compile(r'^[a-z0-9-]+$')
ranked = []
for name, entry in extensions.items():
    if not valid.match(name) or not isinstance(entry, dict):
        continue
    if entry.get('enabled') is False:
        continue
    priority = entry.get('priority')
    if isinstance(priority, bool) or not isinstance(priority, (int, str)):
        priority = 10
    try:
        priority = int(str(priority).replace('_', ''))
    except ValueError:
        priority = 10
    if priority < 1:
        priority = 10
    ranked.append((priority, name))

registered = set(extensions)
if os.path.isdir(extensions_dir):
    for name in os.listdir(extensions_dir):
        if os.path.isdir(os.path.join(extensions_dir, name)) and valid.match(name) and name not in registered:
            ranked.append((10, name))

for _, name in sorted(ranked):
    print(name)
PY
    return $?
  fi

  # No registry: fall back to a directory scan, ordered by name.
  [[ -d "$extensions_dir" ]] || return 0
  find "$extensions_dir" -mindepth 1 -maxdepth 1 -type d -printf '%f\n' 2>/dev/null |
    grep -E '^[a-z0-9-]+$' | sort
}

# Resolve a template name to a file path using the priority stack:
#   1. .specify/templates/overrides/
#   2. .specify/presets/<preset-id>/templates/ (sorted by priority from .registry)
#   3. .specify/extensions/<ext-id>/templates/
#   4. .specify/templates/ (core)
resolve_template() {
  local template_name="$1" repo_root="$2"
  [[ "$template_name" =~ ^[a-z0-9-]+$ ]] || return 1

  local base="$repo_root/.specify/templates"

  # Priority 1: project overrides
  local override="$base/overrides/$template_name.md"
  [[ -e "$override" ]] && { printf '%s\n' "$override"; return 0; }

  # Priority 2: installed presets
  local presets_dir="$repo_root/.specify/presets"
  if [[ -d "$presets_dir" ]]; then
    local preset_id
    while IFS= read -r preset_id; do
      [[ -n "$preset_id" ]] || continue
      local candidate="$presets_dir/$preset_id/templates/$template_name.md"
      [[ -e "$candidate" ]] && { printf '%s\n' "$candidate"; return 0; }
      candidate="$presets_dir/$preset_id/$template_name.md"
      [[ -e "$candidate" ]] && { printf '%s\n' "$candidate"; return 0; }
    done < <(get_sorted_preset_ids "$presets_dir")
  fi

  # Priority 3: extension-provided templates
  local ext_dir="$repo_root/.specify/extensions"
  if [[ -d "$ext_dir" ]]; then
    local extension_id
    while IFS= read -r extension_id; do
      [[ -n "$extension_id" ]] || continue
      local candidate="$ext_dir/$extension_id/templates/$template_name.md"
      [[ -e "$candidate" ]] || candidate="$ext_dir/$extension_id/$template_name.md"
      [[ -e "$candidate" ]] && { printf '%s\n' "$candidate"; return 0; }
    done < <(get_sorted_extension_ids "$ext_dir")
  fi

  # Priority 4: core templates
  local core="$base/$template_name.md"
  [[ -e "$core" ]] && { printf '%s\n' "$core"; return 0; }

  return 1
}

# Print preset ids ordered by (priority, id), honouring .registry enabled flags.
# Falls back to alphabetical directory order when the registry is unusable.
get_sorted_preset_ids() {
  local presets_dir="$1"
  local registry_file="$presets_dir/.registry"
  local py
  py="$(get_python3_command)"

  if [[ -f "$registry_file" ]] && [[ -n "$py" ]]; then
    local output
    if output="$("$py" - "$registry_file" <<'PY' 2>/dev/null
import json
import sys

with open(sys.argv[1], encoding='utf-8') as handle:
    data = json.load(handle)
if not isinstance(data, dict):
    raise SystemExit(1)
presets = data.get('presets')
if presets is None:
    presets = {}
if not isinstance(presets, dict):
    raise SystemExit(1)

import re

valid = re.compile(r'^[a-z0-9-]+$')
ranked = []
for name, entry in presets.items():
    if not isinstance(entry, dict) or not valid.match(name):
        continue
    if entry.get('enabled') is False:
        continue
    priority = entry.get('priority')
    if isinstance(priority, bool) or not isinstance(priority, (int, str)):
        priority = 10
    try:
        priority = int(str(priority).replace('_', ''))
    except ValueError:
        priority = 10
    if priority < 1:
        priority = 10
    ranked.append((priority, name))
for _, name in sorted(ranked):
    print(name)
PY
)"; then
      printf '%s\n' "$output"
      return 0
    fi
  fi

  [[ -d "$presets_dir" ]] || return 0
  find "$presets_dir" -mindepth 1 -maxdepth 1 -type d -printf '%f\n' 2>/dev/null |
    grep -E '^[a-z0-9-]+$' | sort
}

# Read a file byte-for-byte. Command substitution strips trailing newlines, so a
# sentinel character is appended and removed afterwards; otherwise composed
# templates would silently lose their final blank lines.
# Read a file byte-for-byte into the variable named by $2.
# `$(...)` strips trailing newlines, which would silently trim templates; a
# sentinel character plus `printf -v` keeps the exact bytes.
read_file_into() {
  local __var="$1" __file="$2" __content
  __content="$(cat "$__file"; printf 'x')"
  printf -v "$__var" '%s' "${__content%x}"
}

# Run a command and store its output byte-for-byte in the variable named by $1.
capture_into() {
  local __var="$1"
  shift
  local __output
  __output="$("$@"; printf 'x')"
  printf -v "$__var" '%s' "${__output%x}"
}

# Resolve a template name to composed content using composition strategies.
# Reads strategy metadata from preset manifests and composes content from
# multiple layers using replace, prepend, append, wrap, or replace-section.
resolve_template_content() {
  local template_name="$1" repo_root="$2"
  [[ "$template_name" =~ ^[a-z0-9-]+$ ]] || return 1

  local section_engine
  # A missing section engine is only fatal when a replace-section layer (or a
  # manifest carrying a selector) is actually encountered, mirroring the
  # PowerShell twin, which resolves the path lazily.
  section_engine="$(find_section_engine || true)"

  local base="$repo_root/.specify/templates"

  # Priority 1: project overrides always win outright.
  local override="$base/overrides/$template_name.md"
  if [[ -f "$override" ]]; then
    cat "$override"
    return 0
  fi

  local effective_base_found=0
  local -a layer_paths=() layer_strategies=() layer_selectors=() layer_presets=()

  # Priority 2: installed presets, highest priority first.
  local presets_dir="$repo_root/.specify/presets"
  if [[ -d "$presets_dir" ]]; then
    local preset_id
    while IFS= read -r preset_id; do
      [[ -n "$preset_id" ]] || continue
      local manifest="$presets_dir/$preset_id/preset.yml"
      local manifest_declared=0 strategy='replace' selector='' manifest_file=''

      if [[ -f "$manifest" ]]; then
        local parsed
        if ! parsed="$(read_preset_manifest "$manifest" "$template_name" "$section_engine")"; then
          return 1
        fi
        IFS=$'\t' read -r manifest_declared strategy manifest_file selector <<< "$parsed"
      fi

      # Reject absolute paths and parent traversal coming from the manifest.
      if [[ -n "$manifest_file" ]]; then
        case "$manifest_file" in
          /* | ../* | *'/../'* | ..\\* | *'\\..'*) manifest_file='' ;;
        esac
      fi

      local candidate=''
      if [[ -n "$manifest_file" ]]; then
        local mf="$presets_dir/$preset_id/$manifest_file"
        [[ -f "$mf" ]] && candidate="$mf"
      fi
      if [[ -z "$candidate" && "$manifest_declared" != "1" ]]; then
        local cf="$presets_dir/$preset_id/templates/$template_name.md"
        [[ -f "$cf" ]] && candidate="$cf"
        if [[ -z "$candidate" ]]; then
          cf="$presets_dir/$preset_id/$template_name.md"
          [[ -f "$cf" ]] && candidate="$cf"
        fi
      fi

      if [[ -n "$candidate" ]]; then
        layer_paths+=("$candidate")
        layer_strategies+=("$strategy")
        layer_selectors+=("$selector")
        layer_presets+=("$preset_id")
        if [[ "$strategy" == 'replace' ]]; then
          effective_base_found=1
          break
        fi
      fi
    done < <(get_sorted_preset_ids "$presets_dir")
  fi

  # Priority 3: extension-provided templates, always "replace".
  local ext_dir="$repo_root/.specify/extensions"
  if [[ "$effective_base_found" != "1" && -d "$ext_dir" ]]; then
    local extension_id
    while IFS= read -r extension_id; do
      [[ -n "$extension_id" ]] || continue
      local candidate="$ext_dir/$extension_id/templates/$template_name.md"
      [[ -f "$candidate" ]] || candidate="$ext_dir/$extension_id/$template_name.md"
      if [[ -f "$candidate" ]]; then
        layer_paths+=("$candidate")
        layer_strategies+=('replace')
        layer_selectors+=('')
        layer_presets+=("$extension_id")
        effective_base_found=1
        break
      fi
    done < <(get_sorted_extension_ids "$ext_dir")
  fi

  # Priority 4: core templates, always "replace".
  local core="$base/$template_name.md"
  if [[ "$effective_base_found" != "1" && -f "$core" ]]; then
    layer_paths+=("$core")
    layer_strategies+=('replace')
    layer_selectors+=('')
    layer_presets+=('core')
  fi

  ((${#layer_paths[@]} > 0)) || return 1

  # When the top layer replaces, lower layers are irrelevant.
  if [[ "${layer_strategies[0]}" == 'replace' ]]; then
    cat "${layer_paths[0]}"
    return 0
  fi

  # Compose only when at least one layer uses a non-replace strategy.
  local has_composition=0 s
  for s in "${layer_strategies[@]}"; do
    if [[ "$s" != 'replace' ]]; then
      has_composition=1
      break
    fi
  done
  if [[ "$has_composition" != "1" ]]; then
    cat "${layer_paths[0]}"
    return 0
  fi

  # Find the effective base: the first (highest-priority) replace layer.
  local base_idx=-1 i
  for ((i = 0; i < ${#layer_paths[@]}; i++)); do
    if [[ "${layer_strategies[i]}" == 'replace' ]]; then
      base_idx=$i
      break
    fi
  done
  if ((base_idx < 0)); then
    printf "Template '%s' has composing layers but no replace base\n" "$template_name" >&2
    return 1
  fi

  local content
  read_file_into content "${layer_paths[base_idx]}"

  for ((i = base_idx - 1; i >= 0; i--)); do
    local path="${layer_paths[i]}" strat="${layer_strategies[i]}"
    local layer_content
    read_file_into layer_content "$path"

    case "$strat" in
      replace)
        content="$layer_content"
        ;;
      prepend)
        content="$layer_content"$'\n\n'"$content"
        ;;
      append)
        content="$content"$'\n\n'"$layer_content"
        ;;
      wrap)
        if [[ "$layer_content" != *'{CORE_TEMPLATE}'* ]]; then
          printf 'Wrap strategy missing {CORE_TEMPLATE} placeholder\n' >&2
          return 1
        fi
        content="${layer_content//\{CORE_TEMPLATE\}/$content}"
        ;;
      replace-section)
        local py
        py="$(get_python3_command)"
        if [[ -z "$py" ]]; then
          printf 'Python 3 is required to compose replace-section template layers\n' >&2
          return 1
        fi
        local tmp_in tmp_out
        tmp_in="$(mktemp)"
        tmp_out="$(mktemp)"
        printf '%s' "$content" > "$tmp_in"
        if ! "$py" "$section_engine" \
          --preset "${layer_presets[i]}" --artifact "$template_name" \
          --input "$tmp_in" --output "$tmp_out" \
          --selector-base64 -- "${layer_selectors[i]}" "$path"; then
          rm -f "$tmp_in" "$tmp_out"
          return 1
        fi
        read_file_into content "$tmp_out"
        rm -f "$tmp_in" "$tmp_out"
        ;;
      *)
        printf 'Unknown strategy: %s\n' "$strat" >&2
        return 1
        ;;
    esac
  done

  printf '%s' "$content"
}

# Locate markdown_sections.py. A copy next to this script wins; the shared
# helper shipped with the CLI is the fallback.
find_section_engine() {
  local script_dir
  script_dir="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd -P)"
  local candidate
  for candidate in \
    "$script_dir/markdown_sections.py" \
    "$script_dir/../../src/specify_cli/markdown_sections.py"; do
    if [[ -f "$candidate" ]]; then
      printf '%s\n' "$candidate"
      return 0
    fi
  done
  return 1
}

# Read a preset manifest and print
# "<found|absent>\t<strategy>\t<base64 file>\t<base64 selector>".
read_preset_manifest() {
  local manifest="$1" template_name="$2" section_engine="$3"
  local py
  py="$(get_python3_command)"
  if [[ -z "$py" ]]; then
    printf 'Python 3 and PyYAML are required to resolve preset template composition\n' >&2
    return 1
  fi

  local err_file status=0
  err_file="$(mktemp)"
  "$py" - "$manifest" "$template_name" "$section_engine" "$err_file" <<'PY' || status=$?
import base64
import runpy
import sys

try:
    import yaml
except ImportError:
    sys.exit(2)

try:
    with open(sys.argv[1], encoding='utf-8') as handle:
        data = yaml.safe_load(handle)
    if not isinstance(data, dict):
        raise ValueError('manifest root must be a mapping')
    if 'provides' not in data:
        raise ValueError('manifest missing provides section')
    provides = data['provides']
    if not isinstance(provides, dict):
        raise ValueError('manifest provides must be a mapping')
    if 'templates' not in provides:
        raise ValueError('manifest provides missing templates')
    templates = provides['templates']
    if not isinstance(templates, list):
        raise ValueError('manifest templates must be a list')
    if not templates:
        raise ValueError('manifest must provide at least one template')
    valid_types = ('template', 'command', 'script')
    valid_strategies = ('replace', 'prepend', 'append', 'wrap', 'replace-section')
    for entry in templates:
        if not isinstance(entry, dict):
            raise ValueError('manifest template entries must be mappings')
        if 'type' not in entry or 'name' not in entry or 'file' not in entry:
            raise ValueError('manifest template entry missing type, name, or file')
        for field in ('type', 'name', 'file'):
            if not isinstance(entry[field], str):
                raise ValueError('manifest template ' + field + ' must be a string')
        if entry['type'] not in valid_types:
            raise ValueError('invalid manifest template type')
        strategy = entry.get('strategy', 'replace')
        if not isinstance(strategy, str):
            raise ValueError('manifest template strategy must be a string')
        strategy = strategy.lower()
        if strategy not in valid_strategies:
            raise ValueError('invalid manifest template strategy')
        if entry['type'] == 'script' and strategy not in ('replace', 'wrap'):
            raise ValueError('invalid manifest script strategy')
        if strategy == 'replace-section' or 'selector' in entry:
            engine = runpy.run_path(sys.argv[3])
            engine['validate_section_selector'](strategy, entry.get('selector'), present='selector' in entry)
    for entry in templates:
        if entry.get('name') == sys.argv[2] and entry.get('type', 'template') == 'template':
            file_value = base64.b64encode(entry.get('file', '').encode('utf-8')).decode('ascii')
            strategy = entry.get('strategy', 'replace')
            selector = base64.b64encode(entry.get('selector', '').encode('utf-8')).decode('ascii')
            print('found\t' + strategy + '\t' + file_value + '\t' + selector)
            sys.exit(0)
    print('absent\treplace\t')
except Exception as exc:
    with open(sys.argv[4], 'w', encoding='utf-8') as err_out:
        err_out.write(f'manifest_invalid: {exc}')
    sys.exit(3)
PY

  if ((status != 0)); then
    local detail
    detail="$(cat "$err_file" 2>/dev/null || true)"
    rm -f "$err_file"
    if ((status == 2)); then
      printf 'PyYAML is required to resolve preset template composition\n' >&2
    else
      [[ -n "$detail" ]] || detail="python exited with code $status"
      printf 'Invalid preset manifest %s: %s\n' "$manifest" "$detail" >&2
    fi
    return 1
  fi
  rm -f "$err_file"
}