#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
# Compare outputs from the same tracked tree with empty and populated Maven repositories.
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p target
work=$(mktemp -d "$PWD/target/comparison.XXXXXXXX")
export JCARDRUNTIME_REPO="$work/repository"
for mode in cold warm; do
    bash scripts/verify-isolated.sh | tee "$work/$mode.log"
    sed -n 's/^Verification output: //p' "$work/$mode.log" > "$work/$mode.path"
done
cold=$(cat "$work/cold.path")
warm=$(cat "$work/warm.path")
for file in revision.txt SHA256SUMS sdk.sha256 tests.txt {simulator,tool,maven-plugin}-dependencies.txt; do
    diff -u "$cold/$file" "$warm/$file"
done
echo "Matching packages, dependencies, SDK inputs and tests in $cold and $warm"
