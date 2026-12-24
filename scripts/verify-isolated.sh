#!/usr/bin/env bash
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
# Build the tracked working tree away from IDE-managed class directories.
set -euo pipefail
cd "$(dirname "$0")/.."
root=$PWD
python3 scripts/check-licenses.py --source
mkdir -p target
out=$(mktemp -d "$PWD/target/verified.XXXXXXXX")
src=$(mktemp -d)
trap 'rm -rf -- "$src"' EXIT
echo "Verification output: $out"
git rev-parse HEAD > "$out/revision.txt"
git status --porcelain --untracked-files=no >> "$out/revision.txt"
git ls-files -z | tar --null -T - -cf - | tar -C "$src" -xf -
if [[ -f .mvn/wrapper/maven-wrapper.jar ]]; then
    cp .mvn/wrapper/maven-wrapper.jar "$src/.mvn/wrapper/"
fi
cd "$src"
repo=()
if [[ -n "${JCARDRUNTIME_REPO:-}" ]]; then
    [[ "$JCARDRUNTIME_REPO" = /* ]] || { echo "JCARDRUNTIME_REPO must be absolute" >&2; exit 2; }
    repo=("-Dmaven.repo.local=$JCARDRUNTIME_REPO")
fi
export CI=true
./mvnw -v | tee "$out/toolchain.txt"
./mvnw -B "${repo[@]}" clean install
./mvnw -B "${repo[@]}" dependency:tree -DoutputFile=target/dependencies.txt
for module in simulator tool maven-plugin; do
    cp "$module/target/dependencies.txt" "$out/$module-dependencies.txt"
done
python3 scripts/check-licenses.py --packages --bundle "$out"
python3 - "$out" "${JCARDRUNTIME_REPO:-$HOME/.m2/repository}" <<'PYTHON'
from pathlib import Path
import sys
import xml.etree.ElementTree as ET
sys.path.insert(0, "scripts/reference")
from inventory import inputs, sha, verify

out, repo = map(Path, sys.argv[1:])
sdk = repo / "vnd/oracle/javacard-sdk/26.0/javacard-sdk-26.0.zip"
verify(sdk, "26.0")
pins = inputs(sdk, "26.0")
for variant in ("preview-final", "preview"):
    pins[f"26.1/lib/api_classic-{variant}.jar"] = sha(Path(f"simulator/target/imports/{variant}.jar").read_bytes())
(out / "sdk.sha256").write_text("".join(f"{value}  {name}\n" for name, value in pins.items()))
cases = [case for file in Path("simulator/target/surefire-reports").glob("TEST-*.xml")
         for case in ET.parse(file).iter("testcase")]
if not cases:
    raise SystemExit("No simulator test results")
skips = sorted(f"{c.get('classname')}.{c.get('name')}" for c in cases if c.find('skipped') is not None)
(out / "tests.txt").write_text(f"Tests {len(cases)}, skipped {len(skips)}\n" + "".join(s + "\n" for s in skips))
PYTHON
python3 scripts/verify-package.py ${JCARDRUNTIME_REPO:+--repo "$JCARDRUNTIME_REPO"}
# Select the executable and the two primary artifacts without publishing source jars.
cp tool/target/jcardruntime.jar "$out/"
for module in simulator maven-plugin; do
    find "$module/target" -maxdepth 1 -name 'jcardruntime-*.jar' ! -name '*-sources.jar' ! -name '*-javadoc.jar' -exec cp {} "$out/" \;
done
cd "$out"
python3 - <<'PY' | tee SHA256SUMS
from pathlib import Path
import hashlib
jars = sorted(Path('.').glob('*.jar'))
if len(jars) != 3:
    raise SystemExit('Expected exactly three deliverables')
legal = [Path(name) for name in ("LICENSE", "NOTICE", "THIRD-PARTY-NOTICES.md", "LICENSES/MIT.txt")]
for file in jars + legal + sorted(Path("third-party").glob("*/LICENSE")):
    print(hashlib.sha256(file.read_bytes()).hexdigest(), file, sep='  ')
PY
# Advance the bundle baseline only after all packaged checks and hashes succeed.
cd "$root"
library=("$out"/jcardruntime-[0-9]*.jar)
version=${library[0]##*/jcardruntime-}
"${JAVA_HOME:+$JAVA_HOME/bin/}java" "$src/scripts/ReleaseNotes.java" "$out" verified "${version%.jar}" "$src"
