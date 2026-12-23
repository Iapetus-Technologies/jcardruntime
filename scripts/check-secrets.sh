#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
case ${1:-} in
    ""|--index) ;;
    *) echo "Usage: bash scripts/check-secrets.sh [--index]" >&2; exit 2 ;;
esac

# Use the index so unstaged edits cannot hide a staged credential.
umask 077
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
git show :.gitignore > "$tmp/ignore"
git ls-files -ci --exclude-from="$tmp/ignore" > "$tmp/blocked"
if [[ -s $tmp/blocked ]]; then
    echo "Tracked files match the repository ignore rules. Review these paths:" >&2
    cat "$tmp/blocked" >&2
    exit 1
fi
git checkout-index --all --prefix="$tmp/tree/"
flags=(--redact=100 --no-banner --config "$tmp/tree/.gitleaks.toml")
gitleaks dir "${flags[@]}" "$tmp/tree"
if [[ ${1:-} != --index ]]; then
    if [[ $(git rev-parse --is-shallow-repository) == true ]]; then
        echo "Fetch full history before running the publication check." >&2
        exit 1
    fi
    # A merge can bring in files deleted long before the source snapshot.
    roots=$(git rev-list --max-parents=0 HEAD)
    if [[ $roots != cae3e429c13991a80a19c1e5ae5705ea21af8abb ]]; then
        echo "Unexpected history. Check for merges outside the public source snapshot." >&2
        exit 1
    fi
    gitleaks git "${flags[@]}" --log-opts='--all --full-history -m'
    git log --all --format=%B | gitleaks stdin "${flags[@]}"
fi
