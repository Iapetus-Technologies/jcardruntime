#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
cd "$(dirname "$0")/../.."
out=$(mktemp -d)
trap 'rm -rf "$out"' EXIT
cp="tool/target/jcardruntime.jar:$out"
javac -proc:none -cp simulator/target/imports/preview.jar -d "$out" scripts/reference/pqc/Measure.java
javac -proc:none -cp "$cp" -d "$out" scripts/reference/MeasureClient.java
for name in 1281 1282 1283 1793 1794 1795; do
    for seed in 0 1; do
        java -Xms32m -Xmx256m -cp "$cp" MeasureClient "$name" "$seed"
    done
done
