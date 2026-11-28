#!/usr/bin/env bash
# One-off: deletes EVERY release and v* tag of this repository so the global 1.0.0 can be published fresh.
# Run it yourself (needs the GitHub CLI, logged in as the repo owner):  bash scripts/reset-releases.sh
set -euo pipefail
REPO="${1:-biaruuu/KiroApp}"
read -r -p "Delete ALL releases and tags of $REPO? Type yes: " ok
[ "$ok" = "yes" ] || exit 1
gh release list --repo "$REPO" --limit 1000 --json tagName --jq '.[].tagName' | xargs -P 8 -I{} gh release delete {} --repo "$REPO" --cleanup-tag --yes
echo "Done. Now open Actions > Release > Run workflow to publish 1.0.0."
