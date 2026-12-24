#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
"""Exercise the packaged JVM simulator with public ACVP data and disposable PyHPKE keys."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import secrets
import subprocess
import tempfile
from urllib.request import urlopen

HERE = Path(__file__).resolve().parent
BASE = ("https://raw.githubusercontent.com/usnistgov/ACVP-Server/"
        "c719d09ba78c58c8a2083f0967c23fafb2e088bc/gen-val/json-files/ML-DSA-sigVer-FIPS204/")


def vector(name, checksum):
    with urlopen(BASE + name + ".json", timeout=45) as response:
        data = response.read()
    if hashlib.sha256(data).hexdigest() != checksum:
        raise ValueError("Unexpected ACVP input " + name)
    return json.loads(data)["testGroups"]


def ml_dsa(send):
    groups = vector("prompt", "c079f98addbde09bb8a577fa37683fa592a32e82ea116f1de21c91eda8c8c9bb")
    results = vector("expectedResults", "09404115e6ae01df4d7da39d26923f5e7d0f4f4aa8337968e06151ec322e4013")
    valid = {t["tcId"] for g in results for t in g["tests"] if t["testPassed"]}
    tested = set()
    for group in groups:
        mu = group.get("externalMu", False)
        if not mu and group.get("preHash") != "pure":
            continue
        name = group["parameterSet"]
        alg = {"ML-DSA-44": 1793, "ML-DSA-65": 1794, "ML-DSA-87": 1795}[name]
        for case in group["tests"]:
            if case["tcId"] not in valid:
                continue
            ctx = bytes.fromhex(case.get("context", ""))
            payload = bytes.fromhex(case["pk"]) + bytes([len(ctx)]) + ctx
            payload += bytes.fromhex(case["mu" if mu else "message"] + case["signature"])
            send(2 if mu else 1, alg, payload)
            send(2 if mu else 1, alg, payload[:-1] + bytes([payload[-1] ^ 1]), "6988")
            tested.add((name, mu, case["tcId"]))
    if len(tested) != 18 or len({(name, mu) for name, mu, _ in tested}) != 6:
        raise ValueError("Incomplete ML-DSA coverage")
    print("ML-DSA verified 18 ACVP cases and rejected 18 altered signatures")


def dhkem(send):
    from pyhpke import AEADId, CipherSuite, KDFId, KEMId
    for name, bits, ident, kdf in [(4099, 256, 16, 1), (4100, 384, 17, 2), (4101, 521, 18, 3),
                                   (259, 0, 32, 1), (516, 0, 33, 3)]:
        kem = CipherSuite.new(KEMId(ident), KDFId(kdf), AEADId(1)).kem
        public = send(3, name, bits.to_bytes(2, "big"))
        secret, ct = kem.encap(kem.deserialize_public_key(public))
        if send(4, name, ct) != hashlib.sha256(secret).digest():
            raise ValueError("DHKEM applet decapsulation failed")
        pair = kem.derive_key_pair(secrets.token_bytes(80))
        result = send(5, name, pair.public_key.to_public_bytes())
        recovered = kem.decap(result[:-32], pair.private_key)
        if result[-32:] != hashlib.sha256(recovered).digest():
            raise ValueError("DHKEM applet encapsulation failed")
        print("Confirmed both directions", KEMId(ident).name)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dhkem", action="store_true", help="also compare with pyhpke on JDK 21+")
    args = parser.parse_args()
    with tempfile.TemporaryDirectory() as tmp:
        cp = os.pathsep.join(["tool/target/jcardruntime.jar", tmp])
        for path, source in [("simulator/target/imports/preview.jar", "vectors/Probe.java"), (cp, "RuntimeClient.java")]:
            subprocess.run(["javac", "-proc:none", "-cp", path, "-d", tmp, HERE / source], check=True)
        with subprocess.Popen(["java", "-cp", cp, "RuntimeClient", "pqc"], stdin=subprocess.PIPE,
                              stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True) as client:
            def exchange(command, expected):
                print(command, file=client.stdin, flush=True)
                response = client.stdout.readline().strip().lower()
                if response[-4:] != expected:
                    raise ValueError(f"Unexpected status {response[-4:]} for {command[:8]}, expected {expected}")
                return bytes.fromhex(response[:-4])

            def send(ins, name, data, expected="9000"):
                return exchange(f"80{ins:02x}{name:04x}00{len(data):04x}" + data.hex() + "0000", expected)

            exchange("00a4040006f0010203040500", "9000")
            send(6, 0, bytes(1))
            print("Verified offsets, short output, wrong key type and cleared key errors")
            ml_dsa(send)
            if args.dhkem:
                dhkem(send)


if __name__ == "__main__":
    main()
