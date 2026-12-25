#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
"""Exercise an installed JCardRuntime build without loading loose simulator classes."""
import argparse
from collections import Counter
from zipfile import ZipFile
from concurrent.futures import ThreadPoolExecutor
import hashlib
import os
from pathlib import Path
import shutil
import socket
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[1]
CLI = ROOT / "tool/target/jcardruntime.jar"
PROFILE = ROOT / "profiles/development.properties"
AID = "010203040506"
JDK = Path(os.environ["JAVA_HOME"]) / "bin" if os.getenv("JAVA_HOME") else None


def tool(name):
    return str(JDK / name) if JDK else name


def check_cli(args, expected, success=True):
    result = subprocess.run([tool("java"), "-jar", CLI, *args], cwd=ROOT,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, timeout=30)
    if (result.returncode == 0) != success or expected not in result.stdout:
        raise RuntimeError(f"Expected {expected} from {args}, got {result.returncode}\n{result.stdout[-1200:]}")


def verify_classes():
    # Record every intended rewrite, including exceptions, independently of runtime API availability.
    lib, = [jar for jar in (ROOT / "simulator/target").glob("jcardruntime-[0-9]*.jar")
            if not jar.name.endswith(("-sources.jar", "-javadoc.jar"))]
    with ZipFile(ROOT / "simulator/target/sdk/lib/api_classic-3.0.5.jar") as api:
        with ZipFile(lib) as packaged:
            with ZipFile(CLI) as cli:
                for jar in (packaged, cli):
                    counts = Counter(n for n in jar.namelist() if n.endswith(".class"))
                    duplicate = [n for n, count in counts.items() if count != 1]
                    if duplicate or any(n.startswith("java/") for n in counts):
                        raise RuntimeError(f"Duplicate or platform classes in {jar.filename}: {duplicate}")
                for name in api.namelist():
                    if not name.startswith("javacard") or not name.endswith(".class"):
                        continue
                    if packaged.read(name) != cli.read(name):
                        raise RuntimeError(f"Library and CLI differ for {name}")
                manifest = (ROOT / "simulator/target/rewritten.sha256").read_text().splitlines()
                expected = {f"javacard/framework/{name}.class" for name in ("APDU", "Applet", "JCSystem", "Util")}
                if not expected.issubset({line.split()[1] for line in manifest}):
                    raise RuntimeError("Missing framework rewrites")
                for line in manifest:
                    digest, name = line.split()
                    if any(hashlib.sha256(jar.read(name)).hexdigest() != digest for jar in (packaged, cli)):
                        raise RuntimeError(f"Generated class replaced after API processing: {name}")
    print("Checked duplicate classes, API consistency and rewritten class hashes")


def matrix(classes):
    applet = ["--check", "--aid", AID, "--applet"]
    tests = ROOT / "simulator/target/runtime-test-classes"
    hello = [*applet, "com.licel.jcardsim.samples.HelloWorldApplet", tests]
    for jc, suffix in [("3.0.4", "3.0.4"), ("3.0.5", "3.0.5"), ("3.1", "3.1.0"), ("3.2", "3.2.0")]:
        out = classes.parent / ("target " + jc)
        out.mkdir()
        subprocess.run([tool("javac"), "-g", "-proc:none", "-classpath",
                        ROOT / f"simulator/target/sdk/lib/api_classic-{suffix}.jar", "-d", out,
                        classes.parents[1] / "src/main/java/fixture/SessionProbe.java"], check=True)
        for gp in ("current", "api-1.6", "api-1.8"):
            loopback(out, target=jc, profile=gp, quick=True)
    preview = classes.parent / "preview"
    preview.mkdir()
    subprocess.run([tool("javac"), "-proc:none", "-cp", ROOT / "simulator/target/imports/preview.jar",
                    "-d", preview, ROOT / "scripts/reference/pqc/Probe.java"], check=True)
    probe = [*applet, "reference.Probe", preview]
    for target in ("3.0.4", "3.0.5", "3.1", "3.2"):
        check_cli(["--jc-version", target, *probe], "outside target API", False)
    check_cli(["--jc-version", "3.2", "--enable-preview", "final", *probe], "outside target API", False)
    check_cli(["--jc-version", "3.2", "--enable-preview", "all", "--expect-preview", "all", *probe], "preview=all")
    check_cli(["--jc-version", "3.2", "--expect-preview", "all", *probe], "Applet preview mismatch", False)
    check_cli(["--apdu-buffer-size", "32768", "--version"], "APDU buffer size must be", False)
    check_cli(["--t1-in-block-size", "255", "--version"], "T=1 input block size must be", False)
    check_cli(["--t1-receive", "auto", "--version"], "--t1-receive requires", False)
    check_cli(["--logical-channels", "21", "--version"], "Logical channels must be", False)
    check_cli(["--jc-version", "3.1", "--enable-preview", "all", "--version"], "Preview requires", False)
    for jc, feature, api in [("3.0.4", "SensitiveArrays.isIntegritySensitiveArraysSupported()", "3.0.5"),
                             ("3.0.5", "JCSystem.isArrayView(a.getBuffer())", "3.1.0"),
                             ("3.1", "a.getLogicalChannelEncoding()", "3.2.0")]:
        source = classes.parent / "Later.java"
        source.write_text("import javacard.framework.*; public class Later extends Applet {"
                          "public static void install(byte[] b, short o, byte l){new Later().register();}"
                          "public void process(APDU a){" + feature + ";}}")
        subprocess.run([tool("javac"), "-proc:none", "-cp", ROOT / f"simulator/target/sdk/lib/api_classic-{api}.jar",
                        "-d", classes, source], check=True)
        check_cli(["--jc-version", jc, *applet, "Later", classes], "outside target API", False)
    check_cli(["--jc-version", "3.2-preview", "--version"], "Unknown Java Card", False)
    for gp, reason in [("api-1.6", "outside target API"), ("api-1.8", "not implemented by this simulator")]:
        check_cli(["--gp-profile", gp, *applet, "pro.javacard.engine.GlobalPlatformProfileTest$Modern", tests],
                  reason, False)
    check_cli(["--gp-profile", "2.4", "--version"], "Unknown GlobalPlatform profile", False)
    check_cli(["--version"], "GlobalPlatform current card=current scp=scp03-s16")
    check_cli(["--card-profile", PROFILE, "--check"], "maxCommandData=128 discovery=2.3.1")
    check_cli(["--card-profile", PROFILE, "--scp", "scp02", "--check"], "requires SCP03", False)
    check_cli(["--scp", "invalid", "--check"], "Unknown secure channel", False)
    check_cli(["--scp", "scp02", *hello], "Installed class=")
    check_cli(["--card-profile", PROFILE, "--scp", "scp03-s8", "--gp-profile", "api-1.8", *hello],
              "Installed class=")
    print("Packaged CLI target, profile and error checks passed")


def consumer(work, repo):
    project = work / "external consumer"
    shutil.copytree(ROOT / "scripts/consumer", project, ignore=shutil.ignore_patterns("target"))
    classes = project / "target/classes"
    classes.mkdir(parents=True)
    subprocess.run([tool("javac"), "-g", "-proc:none", "-classpath",
                    ROOT / "simulator/target/sdk/lib/api_classic-3.0.5.jar", "-d", classes,
                    project / "src/main/java/fixture/SessionProbe.java"], check=True)
    wrapper = ROOT / ("mvnw.cmd" if os.name == "nt" else "mvnw")
    args = [wrapper, "-B", "-o", "-f", project / "pom.xml"]
    if repo:
        args.append(f"-Dmaven.repo.local={repo.resolve()}")
    subprocess.run([*args, "jcardruntime:trace"], cwd=ROOT, check=True, timeout=90)
    if b"JCardRuntime consumer probe" not in (classes / "fixture/SessionProbe.class").read_bytes():
        raise RuntimeError("Maven plugin did not embed the comment in the consumer class")
    path = os.pathsep.join((str(CLI), str(classes)))
    subprocess.run([tool("javac"), "-proc:none", "-cp", path, "-d", classes,
                    ROOT / "scripts/InterruptionProbe.java"], check=True)
    subprocess.run([tool("java"), "-cp", path, "InterruptionProbe"], check=True, timeout=20)
    return classes


def read_exact(sock, size):
    data = bytearray()
    while len(data) < size:
        block = sock.recv(size - len(data))
        if not block:
            raise EOFError("Virtual reader disconnected")
        data.extend(block)
    return bytes(data)


def session(sock, *, short_run=False, reconnect=False):
    # vpcd frames prefix each message with its two-byte network-order length.
    def send(payload):
        sock.sendall(len(payload).to_bytes(2, "big") + payload)

    def exchange(command, expected):
        send(command)
        response = read_exact(sock, int.from_bytes(read_exact(sock, 2), "big"))
        if response != expected:
            raise RuntimeError(f"Command {command[:4].hex()} returned {len(response)} bytes "
                               f"ending in {response[-2:].hex()}, expected {len(expected)} ending in {expected[-2:].hex()}")

    ok = bytes.fromhex("9000")
    counter = bytes.fromhex("8001000001")
    select = bytes.fromhex("00A4040006" + AID + "00")
    if not reconnect:
        send(b"\x01")
    # The default issuer selected on reset rejects the applet counter command.
    exchange(counter, bytes.fromhex("6982"))
    exchange(bytes.fromhex("00A4040008A00000015112345600"), bytes.fromhex("6F108408A000000151123456A5049F6501809000"))
    exchange(select, ok)
    exchange(counter, b"\x01" + ok)
    if short_run:
        exchange(counter, b"\x02" + ok)
        return
    time.sleep(1.25)  # Previously the default idle timeout interrupted debugging after one second.
    exchange(counter, b"\x02" + ok)
    for size in (1, 255, 256, 262, 5120):
        payload = bytes((i * 31 + i // 256) % 256 for i in range(size))
        length = size.to_bytes(1 if size < 256 else 2, "big")
        lc = length if size < 256 else b"\x00" + length
        exchange(bytes.fromhex("80020000") + lc + payload + length, payload + ok)
    send(b"\x00")
    send(b"\x01")
    exchange(select, ok)
    exchange(counter, b"\x01" + ok)


def attach_debugger(proc, classes, pause_ms):
    # JDWP binds an ephemeral loopback port and prints it before the CLI starts.
    announcement = proc.stdout.readline().strip()
    prefix = "Listening for transport dt_socket at address: "
    if not announcement.startswith(prefix):
        raise RuntimeError(f"Unexpected JDWP startup: {announcement}")
    source = ROOT / "scripts/consumer/src/main/java/fixture/SessionProbe.java"
    install = next(i for i, text in enumerate(source.read_text().splitlines(), 1) if "new SessionProbe()" in text)
    line = next(i for i, text in enumerate(source.read_text().splitlines(), 1) if "++count[0]" in text)
    subprocess.run([tool("java"), "--add-modules", "jdk.jdi", "-cp", classes.parent,
                    "BreakpointProbe", announcement[len(prefix):], str(install), str(line), str(pause_ms)],
                   check=True, timeout=25)


def loopback(classes, *, debug=False, target="3.0.5", profile="current", quick=False):
    digest = hashlib.sha256((classes / "fixture/SessionProbe.class").read_bytes()).hexdigest()
    source = classes.parents[1] / "src/main/java/fixture/SessionProbe.java"
    with socket.socket() as server, tempfile.TemporaryFile(mode="w+t") as events:
        server.bind(("127.0.0.1", 0))
        server.listen(1)
        server.settimeout(15)
        cmd = [tool("java"), "-jar", CLI, "--jc-version", target, "--gp-profile", profile, "--logical-channels", "4", "--events", "--expect-class-sha256", digest, "--source-file", source, "--vsmartcard", "--vsmartcard-host", "127.0.0.1",
               "--vsmartcard-port", str(server.getsockname()[1]), "--vsmartcard-protocol", "T=1",
               "--card-profile", PROFILE, "--applet", "fixture.SessionProbe", "--aid", AID, classes]
        if debug:
            cmd.extend(["--apdu-buffer-size", "4096", "--t1-in-block-size", "64", "--t1-receive", "coalesced"])
            subprocess.run([tool("javac"), "--add-modules", "jdk.jdi", "-d", classes.parent,
                            ROOT / "scripts/BreakpointProbe.java"], check=True)
            cmd.insert(1, "-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:0")
            cmd.extend(["--idle-ms", "750"])
        with ThreadPoolExecutor(max_workers=1) as executor:
            proc = subprocess.Popen(cmd, cwd=ROOT, stderr=events, stdout=subprocess.PIPE if debug else None, text=True)
            try:
                if debug:
                    debugger = executor.submit(attach_debugger, proc, classes, 1500)
                sock, _ = server.accept()
                with sock:
                    sock.settimeout(10)
                    session(sock, short_run=debug or quick)
                if debug:
                    debugger.result(timeout=10)
                # Disconnect with a live session, then reconnect to the same process.
                again, _ = server.accept()
                with again:
                    again.settimeout(10)
                    session(again, short_run=True, reconnect=True)
            finally:
                proc.terminate()
                try:
                    proc.wait(timeout=5)
                except subprocess.TimeoutExpired:
                    proc.kill()
                    proc.wait()
                if proc.stdout:
                    proc.stdout.close()
        events.seek(0)
        lines = events.read().splitlines()
        records = [dict(item.split("=", 1) for item in line.split()[1:])
                   for line in lines if line.startswith("jcard.session.v1 ")]
        order = [r["event"] for r in records]
        if (order[:4] != ["start", "install", "installed", "connected"]
                or order[4:7] != ["reset", "disconnected", "connected"] or order[-1] != "shutdown"
                or [r["seq"] for r in records] != [str(i + 1) for i in range(len(records))]
                or len({r["session"] for r in records}) != 1
                or records[0]["revision"] != hashlib.sha256(CLI.read_bytes()).hexdigest()
                or records[0]["apduBufferSize"] != ("4096" if debug else "261")
                or records[0]["t1InBlockSize"] != ("64" if debug else "254")
                or records[0]["t1Receive"] != ("coalesced" if debug else "segmented")
                or records[0]["channels"] != "4" or records[0]["target"] != target or records[0]["preview"] != "none" or records[0]["gp"] != profile
                or records[1]["class"] != "fixture.SessionProbe" or records[1]["aid"] != AID
                or records[1]["source"] != source.name or records[1]["sha256"] != digest
                or min(int(records[1][key]) for key in ("installLine", "processLine")) <= 0
                or not any(line.startswith("jcard.event.v1 ") for line in lines)):
            raise RuntimeError(f"Invalid lifecycle records {records}")
    if quick:
        print(f"SELECT, counter and reconnect passed for {target} / {profile}")
        return records[0]["session"]
    print("Breakpoint, resume and reconnect passed" if debug else
          "Issuer, selection, pause, 5 KiB echo, power cycle and reconnect passed")
    return records[0]["session"]


def diagnostics(classes):
    check_cli(["--capabilities"], "jcard.capabilities.v1 ")
    check_cli(["--capabilities"], "apduBufferSize=261..32767 t1InBlockSize=1..254 t1Receive=segmented,coalesced")
    check_cli(["--capabilities"], "preview=none,final,all pqc=ML-KEM-512,ML-KEM-768,ML-KEM-1024,ML-DSA-44,ML-DSA-65,ML-DSA-87")
    args = ["--check", "--aid", AID, "--applet", "fixture.SessionProbe", classes]
    check_cli(["--expect-class-sha256", "0" * 64, *args], "Stale applet class", False)
    source = classes.parent / "SessionProbe.java"
    source.touch()
    os.utime(source, (time.time() + 60,) * 2)
    check_cli(["--source-file", source, *args], "Stale or mismatched applet source", False)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, help="Maven repository used for clean install")
    args = parser.parse_args()
    for module in ("simulator", "tool", "maven-plugin"):
        path = ROOT / module / "target/RELEASE-NOTES.txt"
        notes = path.read_text(encoding="utf-8")
        if not notes.startswith("JCardRuntime ") or "Revision " not in notes:
            raise RuntimeError(f"Incomplete release notes in {path}")
    verify_classes()
    with tempfile.TemporaryDirectory() as tmp:
        classes = consumer(Path(tmp), args.repo)
        diagnostics(classes)
        if loopback(classes) == loopback(classes, debug=True):
            raise RuntimeError("Session ID reused after restart")
        matrix(classes)
