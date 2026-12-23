#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
"""Check fork notices, packaged attribution and changes to resolved Maven dependencies."""
import argparse
import re
import shutil
import subprocess
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
# Upstream 7995b4f2 and the public source snapshot have the same tree.
# Compare files without requiring any earlier binary-bearing commits.
BASE_TREE = "cf3321fcf82614b56f91cb6857ac494a0372b978"
MODULES = ("simulator", "tool", "maven-plugin")
INVENTORY = ROOT / "scripts/dependency-inventory.txt"


def check_source():
    paths = subprocess.check_output(
        ["git", "diff", "--name-only", "-z", "--diff-filter=MR", BASE_TREE, "--"], cwd=ROOT
    ).decode().split("\0")
    missing = [p for p in paths if p and b"Modified by JCardRuntime" not in (ROOT / p).read_bytes()]
    if missing:
        raise SystemExit("Missing fork modification notices: " + ", ".join(missing))
    print("Fork modification notices checked against upstream tree " + BASE_TREE[:8])


def check_packages(bundle):
    legal = [Path(p) for p in ("LICENSE", "NOTICE", "THIRD-PARTY-NOTICES.md", "LICENSES/MIT.txt")]
    legal += [p.relative_to(ROOT) for p in sorted((ROOT / "third-party").glob("*/LICENSE"))]
    notices = (ROOT / "THIRD-PARTY-NOTICES.md").read_text(encoding="utf-8")
    for link in re.findall(r"\]\(([^)]+)\)", notices):
        if "://" not in link and Path(link) not in legal:
            raise SystemExit(f"Missing referenced license material: {link}")
    for path in legal:
        if not (ROOT / path).read_bytes().strip():
            raise SystemExit(f"Empty notice: {path}")
    for module in MODULES:
        jars = list((ROOT / module / "target").glob("jcardruntime*.jar"))
        if not any(p.name.endswith("-sources.jar") for p in jars) or not any(
                not p.name.endswith(("-sources.jar", "-javadoc.jar")) and p.name != "jcardruntime.jar" for p in jars):
            raise SystemExit(f"Missing source or binary JAR in {module}/target")
        if module == "tool" and ROOT / "tool/target/jcardruntime.jar" not in jars:
            raise SystemExit("Missing standalone CLI")
        for jar in jars:
            with ZipFile(jar) as archive:
                for path in legal:
                    name = "META-INF/" + path.as_posix()
                    if archive.namelist().count(name) != 1 or archive.read(name) != (ROOT / path).read_bytes():
                        raise SystemExit(f"Missing, duplicate or changed {name} in {jar.name}")
            print(f"License files verified in {jar.name}")
    if bundle:
        for path in legal:
            (bundle / path).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(ROOT / path, bundle / path)


def check_dependencies():
    observed = set()
    for module in MODULES:
        tree = (ROOT / module / "target/dependencies.txt").read_text(encoding="utf-8")
        for line in tree.splitlines()[1:]:
            coord = line.lstrip(" |+-\\").split(" ", 1)[0]
            if coord and not coord.startswith("local.jcardruntime:"):
                observed.add(coord)
    # dependency:tree normalizes timestamped versions to SNAPSHOT.
    observed.update(re.findall(r"\d+\.\d+\.\d+-\d{8}\.\d{6}-\d+", (ROOT / "pom.xml").read_text()))
    expected = {line for line in INVENTORY.read_text().splitlines() if line and not line.startswith("#")}
    if observed != expected:
        for item in sorted(observed - expected):
            print("+ " + item)
        for item in sorted(expected - observed):
            print("- " + item)
        raise SystemExit("Review dependency changes and update THIRD-PARTY-NOTICES.md and scripts/dependency-inventory.txt")
    print("Dependency inventory matches the reviewed build inputs")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", action="store_true", help="compare the checkout with JCardEngine")
    parser.add_argument("--packages", action="store_true", help="verify built JARs and dependency reports")
    parser.add_argument("--bundle", type=Path, help="also copy license materials into this verified bundle")
    args = parser.parse_args()
    if not (args.source or args.packages) or (args.bundle and not args.packages):
        parser.error("use --source or --packages [--bundle DIRECTORY]")
    if args.source:
        check_source()
    if args.packages:
        check_dependencies()
        check_packages(args.bundle)
