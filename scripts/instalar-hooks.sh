#!/usr/bin/env bash
# Activa los hooks de git del repo (scripts/git-hooks) en este clon y en sus worktrees. Una vez por clon.
set -euo pipefail
cd "$(dirname "$0")/.."
git config core.hooksPath scripts/git-hooks
mkdir -p "$(git rev-parse --git-common-dir)/revision"
echo "Hooks activos: $(ls scripts/git-hooks | tr '\n' ' ')"
