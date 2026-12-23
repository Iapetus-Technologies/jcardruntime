#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
if [[ $# != 2 ]]; then
    echo "Usage: bash scripts/verify-upstream-applets.sh /path/to/jcardsim /path/to/JCardEngine" >&2
    exit 2
fi
root=$(cd "$(dirname "$0")/.." && pwd)
jar="$root/tool/target/jcardruntime.jar"
sdk="$root/simulator/target/sdk/lib/api_classic-3.0.5.jar"
if [[ -n "${JAVA_HOME:-}" ]]; then
    export PATH="$JAVA_HOME/bin:$PATH"
fi
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT
javac --release 17 -cp "$jar" -d "$tmp/host" "$root/scripts/UpstreamAppletProbe.java"
for project in jCardSim JCardEngine; do
    echo "Checking $project"
    out="$tmp/$project"
    mkdir -p "$out"
    if [[ $project == jCardSim ]]; then
        src="$1/src/main/java/com/licel/jcardsim/samples"
        javac --release 8 -cp "$sdk" -d "$out" "$src/BaseApplet.java"
    else
        src="$2/simulator/src/test/java/com/licel/jcardsim/samples"
    fi
    javac --release 8 -cp "$sdk:$out" -d "$out" "$src/HelloWorldApplet.java" "$src/Sha1Applet.java"
    classpath="$jar:$tmp/host:$out"
    java -cp "$classpath" UpstreamAppletProbe Sha1Applet false 9000
    if [[ $project == jCardSim ]]; then
        java -cp "$classpath" UpstreamAppletProbe HelloWorldApplet false 9000
    else
        java -cp "$classpath" UpstreamAppletProbe HelloWorldApplet false 6999
        java -cp "$classpath" UpstreamAppletProbe HelloWorldApplet true 9000
    fi
done
