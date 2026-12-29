#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -n "${JAVA_HOME:-}" ]]; then
    export PATH="$JAVA_HOME/bin:$PATH"
fi
standard=tool/target/jcardruntime.jar
legacy=tool/target/jcardruntime-jcardsim.jar
tmp=$(mktemp -d)
trap 'rm -rf -- "$tmp"' EXIT

# Compile against the standard API, then link the same binary against both JARs.
cat >"$tmp/Native.java" <<'JAVA'
import com.licel.jcardsim.utils.AIDUtil;
class Native {
    public static void main(String[] args) {
        var aid = AIDUtil.create("D0000CAFE001");
        byte[] bytes = AIDUtil.select(aid).getBytes();
        if (!java.util.Arrays.equals(bytes, AIDUtil.selectBytes(aid))) throw new AssertionError();
    }
}
JAVA
javac --release 17 -proc:none -cp "$standard" "$tmp/Native.java"
java -cp "$tmp:$standard" Native
java -cp "$tmp:$legacy" Native

# Exercise source resolution with an unchanged jCardSim-style SELECT.
cat >"$tmp/Legacy.java" <<'JAVA'
import com.licel.jcardsim.smartcardio.CardSimulator;
import com.licel.jcardsim.utils.AIDUtil;
import com.licel.jcardsim.utils.ByteUtil;
class Legacy {
    public static void main(String[] args) {
        var card = new CardSimulator();
        var aid = AIDUtil.create("D0000CAFE001");
        byte[] command = AIDUtil.select(aid);
        ByteUtil.requireSW(card.transmitCommand(command), 0x6A82);
    }
}
JAVA
javac --release 17 -proc:none -cp "$legacy" "$tmp/Legacy.java"
java -cp "$tmp:$legacy" Legacy
