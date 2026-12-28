#!/usr/bin/env bash
# Fails if a file of the original app was edited without being listed in allowed-original-files.txt.
# Usage: check-original-files.sh [original commit or branch]
set -euo pipefail
cd "$(dirname "$0")/.."
base="$(git merge-base HEAD "${1:-original}")"
edited="$(git diff --name-only --diff-filter=MDRT "$base" | sort)"
unexpected="$(comm -23 <(echo "$edited") <(grep -v '^#' fire-tv-tests/allowed-original-files.txt | sort) | sed '/^$/d')"
if [ -n "$unexpected" ]; then
  echo "These original files were changed but aren't on the allowed list:"
  echo "$unexpected"
  exit 1
fi
echo "OK: only allowed original files were changed."
