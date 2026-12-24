#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# Download comparison inputs without adding them to the engine classpath.
set -euo pipefail
cd "$(dirname "$0")/.."
for artifact in zip jar:api-classic-3.0.4 jar:api-classic-3.0.5 jar:api-classic-3.1.0 jar:api-classic-3.2.0 jar:api-classic-preview-final jar:api-classic-preview; do
    ./mvnw -B -N org.apache.maven.plugins:maven-dependency-plugin:3.11.0:get \
        -Dtransitive=false "-Dartifact=vnd.oracle:javacard-sdk:26.1:$artifact"
done
