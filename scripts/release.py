#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
"""Create JCardRuntime releases from a verified Git commit. Publishing is opt-in."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from urllib.request import urlopen
from zipfile import ZipFile

VERSION = re.compile(r"v(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)\.(?:0|[1-9][0-9]*)")
DEV = "development"


def run(*args):
    return subprocess.check_output(args, text=True).strip()


def revision(ref):
    return run("git", "rev-parse", "--verify", ref + "^{commit}")


def ancestor(base, tip):
    return subprocess.run(["git", "merge-base", "--is-ancestor", base, tip], check=False).returncode == 0


def project_version():
    return ET.parse("pom.xml").findtext("{*}version")


def set_version(tag):
    """Change only the five project versions in a disposable CI checkout."""
    if not VERSION.fullmatch(tag):
        raise SystemExit("Expected a vX.Y.Z release tag")
    current = f"<version>{project_version()}</version>"
    edits = {}
    for module in (".", "simulator", "tool", "maven-plugin", "scripts/consumer"):
        pom = Path(module) / "pom.xml"
        text = pom.read_text(encoding="utf-8")
        if text.count(current) != 1:
            raise SystemExit(f"Cannot identify the project version in {pom}")
        edits[pom] = text.replace(current, f"<version>{tag[1:]}</version>")
    for pom, text in edits.items():
        pom.write_text(text, encoding="utf-8")


def library_source(directory):
    """Ship the sources matching the timestamped library bundled in the CLI."""
    version = ET.parse("pom.xml").findtext("{*}properties/{*}gppro.version")
    if version != "26.11.29-20261129.202725-1":
        raise SystemExit("Review the GlobalPlatformPro source URL and checksum for this version")
    name = f"globalplatformpro-{version}-sources.jar"
    url = "https://mvn.javacard.pro/public-snapshots/pro/javacard/globalplatformpro/26.11.29-SNAPSHOT/"
    with urlopen(url + name, timeout=45) as response:
        data = response.read()
    if hashlib.sha256(data).hexdigest() != "2c6d0f103acf2ed707affb8124cd6b9a4abf90ee8431a44f6318e1a2ac6a6673":
        raise SystemExit("Unexpected GlobalPlatformPro source checksum")
    output = directory / "globalplatformpro-sources.jar"
    output.write_bytes(data)
    return output


def prepare(directory, tag, sha, previous=None, inputs=Path(".")):
    directory.mkdir(parents=True, exist_ok=True)
    version = project_version() if tag == DEV else tag[1:]
    jars = {"jcardruntime.jar": inputs / "tool/target/jcardruntime.jar"}
    for module, name in (("simulator", "jcardruntime"), ("tool", "jcardruntime-cli"),
                         ("maven-plugin", "jcardruntime-maven-plugin")):
        for suffix in ("", "-sources"):
            jar = inputs / module / "target" / f"{name}-{version}{suffix}.jar"
            # Stable URLs on the rolling prerelease, distinct thin and executable JARs.
            asset = name if module != "simulator" else "jcardruntime-library"
            jars[f"{asset}{suffix}.jar" if tag == DEV else jar.name] = jar
    assets = []
    for name, jar in jars.items():
        with ZipFile(jar) as archive:
            for notice in ("LICENSE", "NOTICE", "THIRD-PARTY-NOTICES.md"):
                if archive.read("META-INF/" + notice) != Path(notice).read_bytes():
                    raise SystemExit(f"Unexpected {notice} in {jar.name}")
        output = directory / name
        output.write_bytes(jar.read_bytes())
        assets.append(output)
    label = f"JCardRuntime-{tag}"
    source = directory / f"{label}.zip"
    run("git", "archive", "--format=zip", f"--prefix={label}/", f"--output={source}", sha)
    legal = directory / "licenses.zip"
    run("git", "archive", "--format=zip", f"--output={legal}", sha, "--",
        "LICENSE", "LICENSES", "NOTICE", "THIRD-PARTY-NOTICES.md", "third-party")
    assets.extend([source, legal, library_source(directory)])
    notes = directory / "RELEASE-NOTES.txt"
    changes = run("git", "log", "--reverse", "--no-merges", "--format=- %h %s",
                  f"{previous}..{sha}" if previous else sha)
    assets.append(notes)
    notes.write_text(f"JCardRuntime {tag} / Maven {version}\nRevision {sha}\n"
                     f"Changes since {previous or 'project inception'}\n\n"
                     f"{changes or 'No new commits.'}\n\n"
                     "See CHANGELOG.md for details and README.md for build instructions.\n",
                     encoding="utf-8")
    sums = directory / "SHA256SUMS"
    sums.write_text("".join(f"{hashlib.sha256(p.read_bytes()).hexdigest()}  {p.name}\n"
                            for p in assets), encoding="ascii")
    return [*assets, sums]


def verify_download(tag, assets):
    """Compare every downloaded release asset with the tested local input, including the manifest."""
    with tempfile.TemporaryDirectory() as tmp:
        run("gh", "release", "download", tag, "--dir", tmp)
        expected = {Path(asset).name: Path(asset) for asset in assets}
        actual = {item.name: item for item in Path(tmp).iterdir()}
        if actual.keys() != expected.keys():
            raise SystemExit("Published release asset list differs from tested inputs")
        for name, path in expected.items():
            if hashlib.sha256(path.read_bytes()).digest() != hashlib.sha256(actual[name].read_bytes()).digest():
                raise SystemExit(f"Published asset differs from tested input: {name}")
        print(f"Verified {len(actual)} downloaded release assets")


def publish():
    ref = os.environ["GITHUB_REF"]
    sha = os.environ["GITHUB_SHA"]
    if os.environ["GITHUB_EVENT_NAME"] != "push" or sha != revision("HEAD"):
        raise SystemExit("Expected a push and the exact verified checkout")
    rolling = ref == "refs/heads/main"
    tag = DEV if rolling else ref.removeprefix("refs/tags/")
    if not rolling and (ref != "refs/tags/" + tag or not VERSION.fullmatch(tag)):
        raise SystemExit("Expected main or a vX.Y.Z tag")
    repo = os.environ["GITHUB_REPOSITORY"]
    api = f"repos/{repo}"
    if rolling and sha != run("gh", "api", f"{api}/commits/main", "--jq", ".sha"):
        print("A newer main revision is available. Skipping stale run.")
        return
    if not rolling and (revision(ref) != sha or not ancestor(sha, "refs/remotes/origin/main")):
        raise SystemExit("Release tags must point to a verified commit on main")

    pages = json.loads(run("gh", "api", "--paginate", "--slurp", f"{api}/releases?per_page=100"))
    releases = {r["tag_name"]: r for page in pages for r in page}
    existing = releases.get(tag)
    if existing and existing["draft"]:
        raise SystemExit("An existing draft needs review before retrying")
    if existing and not rolling:
        print("Version already released. Leaving it unchanged.")
        return
    if existing and (not existing["prerelease"] or existing.get("immutable")):
        raise SystemExit("Cannot update a stable or immutable release")

    # Base the notes on the most recent published version in this commit's history.
    version_tags = {t for t, r in releases.items()
                    if VERSION.fullmatch(t) and not r["draft"] and not r["prerelease"]}
    tags = run("git", "tag", "--merged", sha, "--sort=-version:refname").splitlines()
    previous = next((t for t in tags if t in version_tags), None)
    if existing:
        old = revision("refs/tags/" + DEV)
        if not ancestor(old, sha):
            raise SystemExit("Refusing to move the development tag backwards or across histories")
        if old != sha:
            previous = old
    title = f"JCardRuntime development ({sha[:8]})" if rolling else f"JCardRuntime {tag}"
    url = f"https://github.com/{repo}/blob/{sha}"
    body = (f"**Standalone CLI** — download `jcardruntime.jar` and run `java -jar jcardruntime.jar --version`.\n\n"
            f"Tested revision `{sha}`.\n\n[Build instructions]({url}/README.md#build-locally)"
            f" · [Change log]({url}/CHANGELOG.md)\n\n"
            f"[Third-party terms]({url}/THIRD-PARTY-NOTICES.md) include unresolved Oracle and "
            "GlobalPlatform redistribution rights and GlobalPlatformPro obligations.\n\n"
            "Verify the attached files with `sha256sum -c SHA256SUMS`.")
    with tempfile.TemporaryDirectory() as tmp:
        assets = prepare(Path(tmp), tag, sha, previous, Path("target/release-input"))
        if existing:
            if old != sha:
                run("gh", "api", "--method", "PATCH", f"{api}/git/refs/tags/{DEV}",
                    "-f", f"sha={sha}", "-F", "force=false")
            run("gh", "release", "upload", tag, *assets[:-1], "--clobber")
            run("gh", "release", "upload", tag, assets[-1], "--clobber")
            run("gh", "release", "edit", tag, "--title", title, "--notes", body, "--prerelease")
        else:
            if rolling and run("git", "tag", "--list", DEV):
                raise SystemExit("The development tag already exists without a release")
            flags = ["--prerelease", "--latest=false"] if rolling else ["--verify-tag"]
            run("gh", "release", "create", tag, *assets, "--target", sha,
                "--title", title, "--notes", body, *flags)
        verify_download(tag, assets)
    print(f"Released {tag} at {sha}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--preview", type=Path, help="write development assets locally without GitHub")
    mode.add_argument("--set-version", metavar="TAG", help="set project versions in a CI checkout")
    mode.add_argument("--stage", metavar="TAG", help="stage a versioned release locally without publishing")
    parser.add_argument("--inputs", type=Path, default=Path("."), help="root of versioned build for --stage")
    mode.add_argument("--publish", action="store_true", help="publish from GitHub Actions")
    args = parser.parse_args()
    if args.publish:
        publish()
    elif args.stage:
        if not VERSION.fullmatch(args.stage):
            parser.error("Expected a vX.Y.Z release tag")
        if run("git", "status", "--porcelain", "--untracked-files=no"):
            parser.error("Stage from a clean source revision")
        dest = Path("target") / ("release-" + args.stage)
        if dest.exists():
            parser.error(f"Release directory exists: {dest}")
        with tempfile.TemporaryDirectory(dir=dest.parent if dest.parent.exists() else ".") as tmp:
            bundle = Path(tmp) / "bundle"
            prepare(bundle, args.stage, revision("HEAD"), inputs=args.inputs)
            dest.parent.mkdir(exist_ok=True)
            bundle.rename(dest)
        print(f"Staged local assets in {dest}")
    elif args.set_version:
        set_version(args.set_version)
    else:
        prepare(args.preview, DEV, revision("HEAD"))
