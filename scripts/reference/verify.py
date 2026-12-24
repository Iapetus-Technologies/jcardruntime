#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
"""Verify six CAP variants and compare stable and PQC applet behavior."""
import argparse
import os
from pathlib import Path
import secrets
import shutil
import socket
import subprocess
import tempfile
import time
from zipfile import ZipFile
from inventory import verify, sha

HERE = Path(__file__).resolve().parent
CLI = HERE.parents[1] / "tool/target/jcardruntime.jar"
J25 = Path(os.environ["JAVA25_HOME"]) / "bin"
SDK = Path(os.environ["JC_TOOLS_ZIP"]).resolve()
COMMANDS = ["00a4040006f0010203040500", "8001000002", "8002000002", "8001000002", "807f0000", "8003000002", "8003000002"]
EXPECTED = ["9000", "00009000", "01009000", "01009000", "6d00", "2a019000", "2a029000"]


# Check both sides of the ExtendedLength marker using identical wire commands.
PAYLOAD = bytes(range(256)).hex() * 4
COMMANDS += ["800400000301020303", "800400000301020302", "8005000001",
             "80040000000400" + PAYLOAD + "0400", "8002000002"]
EXPECTED += ["0102039000", "6700", "019000", "6700", "02009000"]


def run(*cmd, private=False, **kwargs):
    result = subprocess.run(cmd, capture_output=True, text=True, timeout=45, **kwargs)
    if result.returncode or "[ SEVERE ]" in result.stdout + result.stderr:
        if not private:
            print(result.stdout, result.stderr)
        raise RuntimeError(f"{Path(cmd[0]).name} failed with status {result.returncode}")
    return result.stdout


def compare(output, extended):
    results = [line[7:] for line in output.splitlines() if line.startswith("result=")]
    expected = EXPECTED.copy()
    if extended:
        expected[-2] = PAYLOAD + "9000"
    if len(results) != len(expected):
        raise RuntimeError(f"Expected {len(expected)} responses, received {len(results)}")
    for index, (got, want) in enumerate(zip(results, expected)):
        if got != want:
            raise RuntimeError(f"APDU {index + 1}: got {len(got)//2} bytes ending {got[-4:]}, "
                               f"expected {len(want)//2} bytes ending {want[-4:]}")
    print("Verified", len(results), "APDUs, ExtendedLength =", extended)


def convert(root, mode, api, marker, kem=768, dsa=65):
    dest = root / (api if kem == 768 else f"{api}-{kem}")
    dest.mkdir()
    source = (HERE / ("pqc" if mode == "all" else ".") / "Probe.java").read_text()
    if mode == "all":
        source = source.replace("ML_KEM_768", f"ML_KEM_{kem}").replace("ML_DSA_65", f"ML_DSA_{dsa}")
    if api == "3.2.0":
        source = source.replace("extends Applet {", "extends Applet implements javacardx.apdu.ExtendedLength {")
    if marker:
        source = source.replace("private byte count;", "private byte count;\n    private " + marker + " feature;")
        source = source.replace("byte[] b = a.getBuffer();",
                                "byte[] b = a.getBuffer();\n        if (feature != null) ISOException.throwIt((short) 0x6F00);")
    (dest / "Probe.java").write_text(source)
    run(J25 / "javac", "--release", "8", "-proc:none", "-cp", root / f"lib/api_classic-{api}.jar",
        "-d", dest, dest / "Probe.java")
    flags = ["-enable-preview", mode] if mode else ["-target", api]
    env = dict(os.environ, JAVA_HOME=str(J25.parent), JC_HOME_TOOLS=str(root))
    run("bash", root / "bin/converter.sh", *flags, "-classdir", dest, "-d", dest,
        "-applet", "0xF0:0x01:0x02:0x03:0x04:0x05", "reference.Probe",
        "reference", "0xF0:0x01:0x02:0x03:0x04", "1.0", env=env)
    cap = next(dest.rglob("*.cap"))
    run("bash", root / "bin/verifycap.sh", *flags, cap, env=env)
    print("Converted and verified", dest.name)
    return cap


def oracle(root, cap, sim, pqc=None, extended=False):
    for line in (HERE.parents[1] / "notes/oracle-linux-26.1.sha256").read_text().splitlines():
        digest, name = line.split()
        if sha((sim / name).read_bytes()) != digest:
            raise SystemExit(f"Unexpected Oracle 26.1 simulator input {name}")
    modules = os.pathsep.join(str(sim / "client" / path) for path in
                              ("AMService/amservice.jar", "COMService/socketprovider.jar"))
    run(J25 / "javac", "-proc:none", "-cp", modules, "-d", root, HERE / "OracleClient.java", HERE / "Pilot.java")
    libs = sim / "runtime/bin"
    binary = shutil.copy2(libs / "jcsl", root / ("jcsl-pqc" if pqc else "jcsl"))
    keys = [secrets.token_hex(16) for _ in range(3)]
    run(J25 / "java", "-jar", sim / "tools/Configurator.jar", "-binary", binary,
        "-SCP-keyset", "01", *keys, "-global-pin", secrets.token_hex(6), "03", private=True)
    config = root / "client.properties"
    config.write_text("".join(f"A000000151000000_scp03{name}_01={key}\n"
                              for name, key in zip(("enc", "mac", "dek"), keys)))
    with socket.socket() as sock:
        sock.bind(("127.0.0.1", 0))
        port = str(sock.getsockname()[1])
    env = dict(os.environ, LD_LIBRARY_PATH=str(libs), OPENSSL_MODULES=str(libs))
    proc = subprocess.Popen([binary, "-p=" + port] + (["-enable-preview"] if pqc else []), cwd=root, env=env,
                            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    try:
        time.sleep(1)
        if proc.poll() is not None:
            raise RuntimeError("Oracle simulator failed to start")
        output = run(J25 / "java", "--module-path", modules, "--add-modules", "ALL-MODULE-PATH",
                     "-cp", root, "OracleClient", config, port, cap, *(["pqc", *map(str, pqc)] if pqc else COMMANDS), private=True)
        if pqc:
            if "PQC verified" not in output:
                raise RuntimeError("Oracle PQC check incomplete")
            print(f"Oracle 26.1 ML-KEM-{pqc[0]} and ML-DSA-{pqc[1]} verified")
        else:
            compare(output, extended)
    finally:
        proc.kill()
        proc.wait()


parser = argparse.ArgumentParser()
parser.add_argument("--tools-only", action="store_true", help="Verify CAPs and JCardRuntime without starting Oracle")
args = parser.parse_args()
if not run(J25 / "javac", "-version").startswith("javac 25"):
    raise SystemExit("JAVA25_HOME must select JDK 25")
with tempfile.TemporaryDirectory() as tmp:
    root = Path(tmp)
    verify(SDK, "26.1")
    with ZipFile(SDK) as archive:
        archive.extractall(root)
    baseline = convert(root, None, "3.1.0", None)
    stable = convert(root, None, "3.2.0", None)
    convert(root, "final", "preview-final", "javacardx.security.bdh.BDHKeyAgreement")
    runtime = J25 if args.tools_only else Path(os.environ["JAVA17_HOME"]) / "bin"
    run(J25 / "javac", "-proc:none", "-d", root, HERE / "Pilot.java")
    previews = []
    for sizes in ((512, 44, 800, 768, 1312, 2420), (768, 65, 1184, 1088, 1952, 3309),
                  (1024, 87, 1568, 1568, 2592, 4627)):
        kem, dsa = sizes[:2]
        previews.append((convert(root, "all", "preview", None, kem, dsa), sizes))
        dest = root / ("preview" if kem == 768 else f"preview-{kem}")
        cp = os.pathsep.join(map(str, [CLI, dest]))
        run(runtime / "javac", "-proc:none", "-cp", cp, "-d", dest, HERE / "RuntimeClient.java")
        result = run(J25 / "java", "-cp", root, "Pilot", *map(str, sizes),
                     runtime / "java", "-cp", cp, "RuntimeClient", "pqc")
        if result.strip() != "PQC verified":
            raise RuntimeError("JCardRuntime PQC check incomplete")
        print(f"JCardRuntime ML-KEM-{kem} and ML-DSA-{dsa} verified")
    for target in ("3.1.0", "3.2.0"):
        cp = os.pathsep.join(map(str, [CLI, root / target]))
        run(runtime / "javac", "-proc:none", "-cp", cp, "-d", root / target, HERE / "RuntimeClient.java")
        compare(run(runtime / "java", "-cp", cp, "RuntimeClient", target, *COMMANDS), target == "3.2.0")
    if args.tools_only:
        raise SystemExit(0)
    J17 = Path(os.environ["JAVA17_HOME"]) / "bin"
    if not run(J17 / "javac", "-version").startswith("javac 17"):
        raise SystemExit("JAVA17_HOME must select JDK 17")
    sim = Path(os.environ["JC_HOME_SIMULATOR"]).resolve()
    oracle(root, baseline, sim)
    oracle(root, stable, sim, extended=True)
    for cap, sizes in previews:
        oracle(root, cap, sim, pqc=sizes)
