#!/usr/bin/env bash
# Gibt den Abschnitt einer Version aus CHANGELOG.md aus: scripts/release-notes.sh v0.7.0
set -euo pipefail
notes="$(awk -v v="## $1" '$0 == v { on = 1; next } /^## / { on = 0 } on' "$(dirname "$0")/../CHANGELOG.md" | sed '/./,$!d')"
if [ -z "$notes" ]; then echo "Kein Abschnitt „## $1“ in CHANGELOG.md" >&2; exit 1; fi
printf '%s\n' "$notes"
