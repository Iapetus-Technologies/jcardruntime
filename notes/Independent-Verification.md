# JCardRuntime independent verification plan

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
2. Compare the [API inputs](../ROADMAP.md#api-inventory-for-all-stages) for each SDK and verify target rejection before preview work.
3. Run the [ML-KEM-768 and ML-DSA-65 pilot](../ROADMAP.md#3-pilot-array-views-and-the-pqc-preview). Require separate API, lifecycle, interoperability and multi-buffer APDU results before advertising support.
