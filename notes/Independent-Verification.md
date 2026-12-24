# JCardRuntime independent verification

## Reference run

On 24 December 2026, the [stable fixture](../scripts/reference/Probe.java) ran as JVM bytecode on JCardRuntime with JDK 17 and as a converted CAP on Oracle Java Card Simulator 26.1 using the JDK 25 client. We built the fixture separately for 3.1.0 and 3.2.0. The 3.1 build omits ExtendedLength and the 3.2 build implements it. The marker controls extended APDU acceptance in these fixtures. Each test starts with a fresh applet and runs all twelve commands in order. The expected values were fixed in the [reference runner](../scripts/reference/verify.py).

| Operation | Command | JCardRuntime | Oracle 26.1 |
|---|---|---|---|
| Select | `00A4040006F0010203040500` | `9000` | `9000` |
| Increment inside an aborted transaction | `8001000002` | `00009000` | `00009000` |
| Persistent increment | `8002000002` | `01009000` | `01009000` |
| Abort another increment | `8001000002` | `01009000` | `01009000` |
| Unknown instruction | `807F0000` | `6D00` | `6D00` |
| Abort view write and increment counter | `8003000002` | `2A019000` | `2A019000` |
| Repeat in the same session | `8003000002` | `2A029000` | `2A029000` |
| Short echo | `800400000301020303` | `0102039000` | `0102039000` |
| Applet rejects insufficient Le | `800400000301020302` | `6700` | `6700` |
| Send before setting outgoing mode | `8005000001` | `019000` | `019000` |
| Extended echo | `80040000000400` + bytes 00–FF repeated four times + `0400` | 3.1 returned `6700`. 3.2 echoed 1,024 bytes and `9000` | Same |
| Recovery after extended command | `8002000002` | `02009000` | `02009000` |

Instruction 04 loops over received segments and sends the complete response. Instruction 05 reports the APDUException reason byte. These checks use the same expected bytes for each simulator.

Instructions 01 and 02 return the count and transaction depth. Instruction 03 returns the restored array byte (`2A`) and the monotonic counter, which advances through each abort. This comparison covers a small stable program. Transport faults, the separate allocation vector and preview operations remain independent test cases.

### PQC verification

On 24 December 2026 the [preview probe](../scripts/reference/pqc/Probe.java) passed as class files in JCardRuntime on JDK 17 with Bouncy Castle 1.87 and as a CAP in Oracle Simulator 26.1. The runner builds three pairs of parameter sets from the same SDK 26.1 full-preview source and installs each on fresh simulators. The separate [JDK 25 host](../scripts/reference/Pilot.java) used its built-in providers and exchanged APDUs in chunks of at most 200 data bytes. The JCardRuntime CLI and its providers stay off the host class path.

| Case | JCardRuntime | Oracle 26.1 | Independent check |
|---|---|---|---|
| ML-KEM-512/768/1024 | Passed | Passed | JDK 25 and the applet each encapsulated to the other side’s raw public key. Both directions produced matching SHA-256 confirmations of the 32-byte secret. |
| ML-KEM-768 seed | Passed | Passed | The 64-byte input d followed by z from [NIST ACVP case 26](https://github.com/usnistgov/ACVP-Server/blob/c719d09ba78c58c8a2083f0967c23fafb2e088bc/gen-val/json-files/ML-KEM-keyGen-FIPS203/internalProjection.json) produced the expected public-key SHA-256 digest and the same encoding on repeat. The derived key also passed encapsulation and confirmation. |
| ML-DSA-44/65/87 | Passed | Passed | Host imported each public key, verified an ordinary signature on an 801-byte message and rejected an altered message. |
| Key size queries | Passed | Passed | Each applet reported its selected KEM and DSA sizes and the matching KEM seed key size. |

The [simulator tests](../simulator/src/test/java/pro/javacard/engine/JavaCardVersionTest.java) cover all four ML-DSA selectors at all three sizes. Seed signing, OneShot and SecretKey destinations currently have local test evidence. See [preview limits](Compatibility.md#preview-coverage).

### Independent preview vectors

[The vector runner](../scripts/reference/vectors.py) exercises the packaged simulator over extended APDUs. It pins the public [NIST ML-DSA verification inputs](https://github.com/usnistgov/ACVP-Server/tree/c719d09ba78c58c8a2083f0967c23fafb2e088bc/gen-val/json-files/ML-DSA-sigVer-FIPS204) and expected results by SHA-256. It also checks negative offsets, input overrun, short secret output, wrong key type and cleared keys.

| Parameter set | Context case IDs | External μ case IDs |
|---|---|---|
| ML-DSA-44 | 1, 3, 7 | 94, 95, 102 |
| ML-DSA-65 | 32, 43, 44 | 122, 127, 133 |
| ML-DSA-87 | 63, 65, 73 | 154, 157, 161 |

The 0.1.0 candidate accepted all 18 signatures and rejected all 18 altered signatures on JDK 17 and 25. These vectors cover verification. Independent checks for generating signatures with these options remain open.

On JDK 25, [PyHPKE](https://pypi.org/project/pyhpke/0.6.3/) and the simulator encapsulated to each other's disposable public keys on P-256, P-384, P-521, X25519 and X448. SHA-256 confirmations of each recovered secret matched in both directions. The Python dependency is confined to the optional reference check. Run from the repository root after packaging, with JDK 25 on PATH.

```sh
python3 scripts/reference/vectors.py
python3 -m venv target/reference-env
target/reference-env/bin/python -m pip install pyhpke==0.6.3
target/reference-env/bin/python scripts/reference/vectors.py --dhkem
```

### Preview measurements

Run `bash scripts/reference/measure.sh` on Linux after packaging. These results used JDK 17, a fresh JVM per row and representation, a 32–256 MiB heap, ten warm-up APDUs and the median of 31 timed APDUs. Each operation uses an existing key to decapsulate a ciphertext or sign a 64-byte message. The clock includes simulator dispatch and excludes setup. Peak RSS comes from Linux VmHWM and includes the whole process, startup and key generation. Shared host load and garbage collection affect both measurements.

| Private operation | Expanded ms | Seed ms | Expanded peak KiB | Seed peak KiB |
|---|---:|---:|---:|---:|
| ML-KEM-512 | 3.307 | 2.952 | 96672 | 95220 |
| ML-KEM-768 | 3.585 | 4.733 | 98196 | 97960 |
| ML-KEM-1024 | 3.238 | 4.292 | 98236 | 98464 |
| ML-DSA-44 | 3.412 | 4.051 | 95836 | 96572 |
| ML-DSA-65 | 3.704 | 4.738 | 95968 | 98708 |
| ML-DSA-87 | 4.150 | 4.087 | 97828 | 98140 |

### Reproduce the run

Use an unconfigured Linux Oracle 26.1 simulator with the required 32-bit libraries and an isolated development host. Follow the [Oracle simulator guide](https://docs.oracle.com/en/java/javacard/3.2/jcdksu/java-card-development-kit-simulator-user-guide.pdf) for platform requirements. The local job checks [simulator hashes](oracle-linux-26.1.sha256), configures a disposable binary copy with random test values, connects through the socket provider and removes the temporary directory on exit. Keep the simulator port private. The simulator and its configuration stay outside Git.

```sh
export JC_HOME_SIMULATOR=/path/to/oracle-simulator
make reference JAVA17=/path/to/jdk17 JAVA25=/path/to/jdk25
```

The job uses Maven's default local repository. [cache-jcdk.sh](../scripts/cache-jcdk.sh) fetches SDK 26.1 and six classifiers. [inventory.py](../scripts/reference/inventory.py) checks each classifier against the archive, verifies [SDK and export hashes](sdk-inputs.sha256) and compares the [declaration report](API-Inventory.md) with the packaged CLI. After reviewing a changed API, regenerate with `python3 scripts/reference/inventory.py --write`. The hash pins remain independent of report generation.

| SDK 26.1 compilation | Converter and verifier options | Evidence |
|---|---|---|
| Stable 3.1 | `-target 3.1.0` | Converted, verified, installed and executed |
| Stable 3.2 | `-target 3.2.0` | Converted, verified, installed and executed |
| Final preview | `-enable-preview final` | Converted and verified with a BDHKeyAgreement type reference |
| Full preview | `-enable-preview all` | Converted, verified, installed and executed three builds of the PQC probe |

Each variant has its own API class path and output directory. Hosted JDK 25 verification uses `--tools-only` to run both stable builds and the PQC probe against JCardRuntime and check all six CAPs. The local comparison adds execution on Oracle.

### Build and migration evidence

For phase 5, Linux CI-mode builds on JDK 17 and 25 each passed 346 of 347 simulator tests. Both skipped the physical reader. A separate JDK 21 run passed the five-curve DHKEM test. The packaged CLI passed all twelve stable Java Card and GlobalPlatform combinations.

For phase 4, Linux CI-mode builds on JDK 17 and 25 each passed 340 of 341 simulator tests. The physical-reader case was skipped because no reader was configured.

For phase 3, Linux CI-mode builds on JDK 17 and 25 each passed 327 of 328 simulator tests. The physical reader case was skipped because no reader was configured. The packaged CLI exercised the twelve stable target and GP profile combinations and the 3.2 full-preview installation. The SDK input check and release tests also passed.

The separate JCardEngine baseline at `7995b4f2` passed 290 of 291 tests in Linux JDK 17 CI mode. The skipped case needs a physical reader. The baseline CLI SHA-256 was `cd96a086dc040274be122c95bcb0662914f6d7063759fc6361130c1c23a42f45`. The [upstream migration probe](../scripts/verify-upstream-applets.sh) passed SHA-1 and HelloWorld checks for both projects, including the JCardEngine marker requirement. Repeat on each release candidate.

The pre-change JCardRuntime control at `67950e9` produced identical simulator, CLI and plugin JAR hashes, notices and dependency reports with empty and populated Maven caches. Both runs passed 319 tests and skipped the physical reader. The [comparison script](../scripts/compare-builds.sh) additionally compares the SDK hash list and individual skipped cases. Use only the resulting checksums, test summaries and reviewed notices for sharing. Keep caches, tool binaries and raw logs local.

## Reference review · 21 December 2026

Comparison source [Licel jCardSim e5bafab3](https://github.com/licel/jcardsim/tree/e5bafab3f5d393e2b74fd48772ccf73615868930). The review covered source code. The table describes the evidence to collect in future runs.

| Reference inspected | Design question for JCardRuntime | Independent acceptance evidence |
|---|---|---|
| [Preview profile](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/pom.xml) and [interoperability notes](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/PQC-INTEROP.md) | How should preview sources, fixtures and tool requirements stay separate from stable builds? | Compile fixtures with the pinned Oracle API in isolated directories. Run one positive preview case and prove stable targets reject the same references. |
| [PQCKeyFactoryProxy](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/src/main/java/com/licel/jcardsim/crypto/PQCKeyFactoryProxy.java) | How should factory operations, generation and expansion be separated from provider code? | Derive signatures, states and exceptions from [Oracle PQCKeyFactory](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/security/pqc/PQCKeyFactory.html). Write original tests for creation, initialization, clearing and invalid arguments. |
| [ML-KEM Java interoperability test](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/src/test/java/com/licel/jcardsim/crypto/MLKEMJavaInteropTest.java) | Which operations require a separate host implementation or a specific JDK? | Pin the actual providers on both sides. Check [Oracle KEM](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/crypto/kem/KEM.html) and [Signature](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/security/Signature.html) contracts and independently sourced [FIPS 203](https://doi.org/10.6028/NIST.FIPS.203) and [FIPS 204](https://doi.org/10.6028/NIST.FIPS.204) test evidence. A shared provider counts as integration evidence only. |

## How to evaluate a feature

1. Record the SDK revision, API symbol or behavior, normative source and expected result before comparing implementations. Cover return values, exception reasons and observable state after each call.
2. Compile an original applet against the intended reference API. Check the generated JCardRuntime API separately. Keep Oracle stubs off the runtime classpath.
3. Exercise the library and packaged CLI with the same applet. Capture sanitized APDU outcomes. For Oracle comparison, separately convert the fixture using the supported reference toolchain. JCardRuntime continues to execute class files.
4. Where available, compare with the Oracle simulator and an independently implemented provider or published vectors. Record vector provenance and case IDs. Verify randomized signatures independently and use confirmation values for shared secrets. Keep test secrets out of logs.
5. Run jCardSim as an optional second comparison. Investigate disagreements against the specification. An unresolved discrepancy stays open even if both simulators agree. Never change expected values solely to match either implementation.
6. Report each case as passed, failed, unsupported or unverified, with the tested commit, settings, tool versions, provider identity, evidence and reason for any skip. Distinguish observed compatibility from certification.

## Reference milestones

1. Establish a stable baseline with a minimal applet, then compare interrupted APDUs and recovery using the [runtime test plan](../ROADMAP.md#1-improve-the-development-simulator). Record any transport faults the reference harness cannot reproduce.
2. Compare the [API inputs](../ROADMAP.md#api-inventory-for-all-stages) for each SDK and verify target rejection when updating the preview.
3. Repeat [all six parameter sets](../ROADMAP.md#5-expand-the-261-preview). Require separate API, lifecycle, interoperability and multi-buffer APDU results before advertising support.
