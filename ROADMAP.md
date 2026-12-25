# JCardRuntime roadmap

JCardRuntime runs JVM class files for Java Card applet development and IDE debugging. See the [compatibility guide](notes/Compatibility.md) for current behavior and limitations.

## What changed since JCardEngine

The [JCardEngine baseline](CHANGELOG.md#jcardengine-baseline--29-november-2026) already provided a Java Card 3.0.5 simulator, CLI, trace plugin, virtual readers and GlobalPlatform management with SCP02 and SCP03.

As of 24 December 2026, the completed changes below are available in the development build. The [change log](CHANGELOG.md) gives the dated history and test results. Sections 1 through 5 record the simulator milestones. Section 6 records release preparation for 0.1.0.

| Area | Completed since the fork | Remaining work |
|---|---|---|
| Java Card APIs | Added [per-card target selection](README.md#choose-a-java-card-target) for 3.0.4, 3.0.5, 3.1 and 3.2, installation checks and selected newer methods. The default remains 3.0.5. | Expand partial 3.1 and 3.2 support and verify declarations and behavior on all four targets. |
| APDUs | Added configurable logical channels, MANAGE CHANNEL and [per-card APDU buffer and T=1 receive settings](notes/Tool-Integration.md#configure-apdu-delivery). Corrected send bounds and extended length handling. Verified a 5 KiB echo, controlled T=0 and T=1 interruptions and recovery on the next command. | Compare reader-specific transport behavior against reference devices. |
| Applet lifecycle | Fixed cleanup after failed registration and refused selection. Added per-channel selection and final deselection cleanup. Tested [retry, removal and transient state](notes/Compatibility.md#installation-and-ownership). | Verify default applet selection and multiple interfaces. |
| Transactions | Added [rollback and commit capacity tracking](notes/Compatibility.md#persistent-transactions) for instrumented fields, array writes and supported atomic operations. Compared view and counter rollback with Oracle. | Compare the [transaction vector](notes/Compatibility.md#transaction-comparison) with physical cards. |
| Context and memory | Added [array ownership checks and configurable memory budgets](notes/Compatibility.md#context-isolation-and-memory-budgets). Checked shareable boundaries, temporary references and reclamation after package data is released. | Expand coverage of provider-managed storage and uninstrumented helpers. |
| GlobalPlatform | Added [applet API profiles](notes/Compatibility.md#globalplatform-profiles), card settings, CLI secure channel selection and optional 2.3.1 discovery. | Verify management behavior separately from discovery and implement missing API methods. [SCP11](#scp11) follows existing secure channel regression tests. |
| Development tools | Added installation checks, command events and configurable idle timeouts. Added [versioned session records](notes/Tool-Integration.md) and verified install and command breakpoints, resume and reconnect. | Maintain the twelve reader combinations and expand applet behavior coverage. |
| PQC preview | Added explicit preview selection and [verified all six ML-KEM and ML-DSA parameter sets](notes/Independent-Verification.md#pqc-verification) with JDK 25 on both simulators. | Extend independent signature generation checks to contexts and external μ. |
| Builds and distribution | Added [isolated verification](README.md#verify-the-packaged-simulator), the 12-combination CLI execution test, license and secret scans, and [automated releases](README.md#releases). | Repeat the tests on release candidates and resolve [binary redistribution rights](THIRD-PARTY-NOTICES.md#vendor-api-inputs-requiring-distribution-review). |

**Order of work** — Use section 6 for each publication and track stable compatibility blockers in section 4. Advance [SCP11](#scp11) through the parallel GlobalPlatform workstream. Stable releases can proceed independently of the preview.

## 1. Improve the development simulator

**Completed 24 December 2026** for JVM development sessions. The [compatibility guide](notes/Compatibility.md) records the boundaries of the model.

| Area | Completed work and evidence |
|---|---|
| APDUs | [Transfer recovery](simulator/src/test/java/com/licel/jcardsim/base/TransferRecoveryTest.java) covers short and extended applets, repeated reads, CLA chaining, no-chaining limits, insufficient Le, missing T=0 GET RESPONSE and reissue, partial T=1 receive and send, rollback and retry. |
| IDE sessions | The [external client](scripts/verify-package.py) checks executable and class identity, source metadata, stale inputs, separate launches, install and command breakpoints and reconnect without power-up. [Session records](notes/Tool-Integration.md#session-records) supplement the existing command format. Removed secure-channel payload dumps. |
| Transactions | [Transaction tests](simulator/src/test/java/com/licel/jcardsim/base/PersistentTransactionTest.java) check allocation rollback, atomic library writes, overlapping non-atomic updates and commit capacity. [Comparison results](notes/Compatibility.md#transaction-comparison) distinguish the simulator models. |
| Context and memory | [Context tests](simulator/src/test/java/com/licel/jcardsim/base/ContextMemoryTest.java) cover private objects and keys at shareable boundaries, global reference storage, retained statics, deletion requests and unsupported sensitive operations across callbacks and reset. |

The [packaged transfer probe](scripts/InterruptionProbe.java) interrupts a partial response and retries the same command without reopening the session. Physical-card validation and broader reference inputs belong to section 2.

## 2. Verify builds and reference inputs

**Verification milestone reached on Linux, 24 December 2026.** See the [reference run](notes/Independent-Verification.md#reference-run) and [API inventory](notes/API-Inventory.md). Hosted CI outcomes and Windows checks are recorded separately on each push.

| Area | Evidence |
|---|---|
| Reproducibility | [Cold and warm builds](scripts/compare-builds.sh) compare JAR hashes, dependencies, SDK inputs and skips. The upstream baseline has a separate result. Maven distribution and wrapper hashes are pinned. |
| IDE isolation | Maven now uses separate simulator output directories. [Package checks](scripts/verify-package.py) detect duplicate classes and overwritten API rewrites in the simulator and CLI. |
| Execution | A consumer with spaces in its path compiles against each stable API, selects the applet and exercises commands and reconnect across all twelve profiles. Negative target, GP and startup cases and the [upstream migration probe](scripts/verify-upstream-applets.sh) remain release checks. |
| Reference | SDK 26.1 classifiers match the ZIP. JDK 25 converts and verifies stable, final preview and full preview CAPs. The stable fixture returned five identical responses on Oracle 26.1 and JCardRuntime. |

### API inventory for all stages

The [build](simulator/pom.xml) uses SDK 26.0 for stable inputs and pins the two 26.1 preview indexes separately. The table counts `.class` entries, including nested types, in each SDK ZIP’s `lib/api_classic-*.jar`. These counts help detect input mistakes. They do not measure implementation coverage.

| API input | SDK 26.0 | SDK 26.1 |
|---|---:|---:|
| 3.0.4 | 99 | 99 |
| 3.0.5 | 122 | 122 |
| 3.1.0 | 163 | 163 |
| 3.2.0 | 165 | 165 |
| preview-final | 166 | 166 |
| preview | 166 | 175 |

The [generated differences](notes/API-Inventory.md) cover both SDKs, including hierarchy, visibility, descriptors, constants, exceptions and export file hashes. SDK 26.1 changed 47 full-preview declarations and six full-preview export files. Stable and final-preview declarations and exports matched across revisions. The [version tests](simulator/src/test/java/pro/javacard/engine/JavaCardVersionTest.java) exercise separate dependencies and concurrent 3.0.4 and 3.0.5 cards despite their shared version word.

**Ongoing for each implementation stage** — Resolve the Open entries for that stage against the corresponding specification. Record mandatory or optional status, implementation, positive and negative fixtures, results and limitations in the [behavior table](notes/Compatibility.md#tested-boundaries). Preserve 3.0.5 migration coverage.

## Parallel work on GlobalPlatform

1. Build a 2.3.1 management profile alongside the [applet API profiles](notes/Compatibility.md#globalplatform-profiles). Compare lifecycle transitions, privileges, registry formats, denied commands and discovery with sanitized APDU transcripts tied to card model and firmware.
2. Compare the contactless 1.4.2 specification with the 1.4 package in the build. Address the [two core and five contactless placeholders](notes/Compatibility.md#globalplatform-profiles). Test broker, interface, card information, ATR and unsupported operations individually. Keep explicit rejections until each contract is implemented.
3. Exercise wrapped command limits in [SCP02](simulator/src/main/java/pro/javacard/engine/globalplatform/SCP02SecureChannel.java) and [SCP03](simulator/src/main/java/pro/javacard/engine/globalplatform/SCP03SecureChannel.java), including S8 and S16. Verify short and extended lengths, rejection without truncation and recovery. Check [security domain](simulator/src/main/java/pro/javacard/engine/globalplatform/SecurityDomainApplet.java) activation warnings, privilege changes, registry updates and explicit handling of unsupported delegated management and tokens.
4. Add 2.2.1 and [2.4](https://globalplatform.org/specs-library/) behavior profiles as reference evidence becomes available. Test SCP02 rejection for 2.4, key purposes and audit changes. Verify the default management workflow with every profile change.

**Milestone** — Select and report management behavior independently of applet API, discovery and secure channel. Reject incompatible combinations with a diagnostic. Publish command-level results per profile and preserve the current defaults.

### SCP11

**Planned after the SCP02 and SCP03 regression checks in item 3 of the GlobalPlatform workstream.** SCP11 is independent of the Java Card 3.2 preview and is outside the release criteria for the current simulator. The CLI currently offers SCP02, SCP03 S8 and SCP03 S16. The default remains SCP03 S16.

Use [GlobalPlatform Amendment F v1.4](https://globalplatform.org/specs-library/secure-channel-protocol-11-amendment-f/) as the reference. Proposed order for the development simulator follows.

1. Define the supported certificate formats, trust anchors, security domain configuration and key lifecycle with disposable credentials. Separate session state by logical channel and test close, reset and failed authentication.
2. Start with SCP11a and an independent host client. Verify certificate validation, mutual authentication, receipts, secure messaging and clean recovery from rejected commands. Compare sanitized transcripts with an independent implementation.
3. Evaluate SCP11b and SCP11c individually. Report each verified variant through card settings, CLI capabilities and session records. Reject unimplemented variants without falling back to another protocol.

**Acceptance** requires successful protected management commands, negative tests for untrusted credentials and altered messages, regression coverage for existing channels and documentation of the exact profile and reference client. Keep private keys and session secrets out of events and fixtures.

## 3. Pilot array views and the PQC preview

**Milestone reached on 24 December 2026.** The [same applet source](scripts/reference/pqc/Probe.java) passed on JCardRuntime as JVM classes and on Oracle Simulator 26.1 as a converted CAP. See [independent results](notes/Independent-Verification.md#pqc-verification) and [supported operations](notes/Compatibility.md#preview-coverage).

| Experiment | Result |
|---|---|
| API boundary | Added separate 3.2 preview settings and checked declarations against 26.1. All four stable targets and final preview reject the PQC factory and the inlined ML-DSA identifier. |
| Provider and transport | The existing Bouncy Castle 1.87 dependency provides public APIs for expanded and seed keys, ML-KEM-768 decapsulation and ML-DSA-65 signing and verification. JDK 25 verified both operations across multiple APDUs. External μ passed a simulator round trip. |
| [Array views](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/JCSystem.html) | Byte arrays retain JVM type and length. Instrumented indexing and Util operations resolve to the original storage. Tests cover overlap, permissions, rollback, temporary storage and a recipient in another context. |

Sections 4 and 5 record the follow-up work on primitive views, provider integration and independent verification.

## 4. Expand stable Java Card 3.1 and 3.2 coverage

**Completed 24 December 2026 for partial stable profiles.** The milestone requires a passing behavior test or an explicit release blocker for each mandatory change. The [declaration report](notes/API-Inventory.md#stable-release-checks) records changes from the preceding SDK target. The [behavior tables](notes/Compatibility.md#stable-release-blockers) distinguish tested variants, unsupported features and outstanding verification. Full stable compatibility remains blocked.

| Workstream | Delivered and tested | Follow-up |
|---|---|---|
| Framework and runtime | Configurable logical channels, per-channel selection, multiselect callbacks and last-channel cleanup. Extended array views to boolean, short and int. Compared byte-view rollback against Oracle on both targets. | Check default applets, interface switching, remaining view consumers and lifetime rules. |
| Buffers and optional interfaces | Tested ByteBuffer bounds, byte order, read-only slices, aliasing and rollback. Recorded unavailable event and serial services. | Verify direct storage accounting and classify hardware-dependent exclusions. |
| Resources | Added class-relative binary resources, read-only slices and payload measurement. Checked ownership, ranges and missing files. | Extend memory accounting beyond cached payloads. |
| Security services | Tested certificate field callbacks, counter widths and overflow, injected uptime, duration arithmetic and reset lifetime. | Complete certificate key and verification callbacks and validate malformed inputs. |
| Cryptography | Added XEC, EdDSA, seeded generation, generic secrets, HKDF, TLS label expansion, intermediate digests, configurable RSA and external-access random factory coverage. | Verify remaining parameters, key lifetimes and cross-context use. Track optional exclusions by variant. |
| Tooling | Added channel configuration and preview checks to the [launch contract](notes/Tool-Integration.md). Ran [independent 3.1 and 3.2 fixtures](notes/Independent-Verification.md#reference-run) through JVM execution and separate CAP conversion, verification and Oracle execution. | Maintain separate build and runtime evidence as coverage grows. |

## 5. Expand the 26.1 preview

**Completed 24 December 2026 for the six ML-KEM and ML-DSA parameter sets.** The [independent comparison](notes/Independent-Verification.md#pqc-verification) exercised each set on JCardRuntime and Oracle Simulator 26.1 with a separate JDK 25 verifier. The [compatibility guide](notes/Compatibility.md#preview-coverage) lists the remaining verification work and unsupported variants.

| Workstream | Delivered | Remaining evidence |
|---|---|---|
| Module-lattice keys | PQCKeyFactory and KeyPair generation, seed expansion, public derivation, import and export, clearing, regeneration, transaction abort, interrupted command and reset tests. | Validate additional malformed imports and mid-operation power loss on reference devices. |
| ML-KEM-512, 768 and 1024 | Both directions with JDK 25. Tested separate and combined interfaces, seed expansion, encoded and object keys, array and selected SecretKey outputs, length errors and provider implicit rejection. | Compare SecretKey destinations and failure codes with additional implementations. |
| ML-DSA-44, 65 and 87 | Independently verified ordinary signatures. Tested all four selectors, OneShot, multipart messages, context handling, external μ, reuse and negative cases locally. | Phase 6 verified NIST context and external μ signatures. Extend independent generation coverage. |
| DHKEM | P-256, P-384, P-521, X25519 and X448 round trips on JDK 21 and 25. JDK 17 reports unavailable. | Phase 6 confirmed both directions with PyHPKE on all five curves. |
| Final preview | Checked BDH and ECSDSA declarations and rejection behavior across profiles. | Implement BDH and both ECSDSA variants when provider and reference coverage are available. |
| Resource use | [Measured](notes/Independent-Verification.md#preview-measurements) latency and peak process memory for both private key forms at each size. | Repeat on target deployment hosts. |

## 6. Prepare a release

**0.1.0 development release candidate · 24 December 2026.** Local release preparation covers the tested profiles below. Publication is a separate step. The [workflow](.github/workflows/robot.yml) requires three Linux jobs and Windows JDK 17 before publishing on a push. A version tag creates a permanent release. A push to main updates the rolling prerelease.

| Coverage | Candidate evidence and limits |
|---|---|
| Java Card | [3.0.4, 3.0.5, 3.1 and 3.2](notes/Compatibility.md#tested-boundaries) use separate API indexes. Default 3.0.5. [Stable release blockers](notes/Compatibility.md#stable-release-blockers) limit compatibility claims. |
| GlobalPlatform | All twelve combinations of stable Java Card and applet API profiles passed packaged selection, command and reconnect tests. SCP02 and SCP03 S8/S16 remain available. [SCP11](#scp11) is planned. |
| Preview | All six module-lattice sets passed [Oracle and independent checks](notes/Independent-Verification.md#pqc-verification). NIST context and external μ verification and two-way DHKEM comparisons passed. [Limits](notes/Compatibility.md#preview-coverage) include BDH and ECSDSA. |
| APDUs | Both stable probes matched Oracle Simulator 26.1 on [twelve commands each](notes/Independent-Verification.md#reference-run), including extended transfer, rejection and recovery. |
| Migration | Unchanged [jCardSim and JCardEngine samples](notes/Simulator-Comparison.md#can-i-move-an-existing-305-applet) passed with documented marker settings. Keep applet dependencies separate from the host. |
| Build | Linux JDK 17, 21 and 25 each passed 346 simulator tests. One physical-reader test was skipped per run. All seven versioned JARs matched byte for byte across two clean JDK 17 builds with a populated dependency cache. Windows remains a hosted CI check. |
| Distribution | [Stage and verify](README.md#releases) the CLI, library, plugin, source archives, notices, release notes and checksums. Preserve the downloaded and verified development build at `91c80047` for rollback. |

### Publication checks

Review the [public history and credentials](CONTRIBUTING.md#keeping-credentials-out-of-git), author identities, intended refs and repository protection settings before a push. Keep the source snapshot free of historical binary ancestry. Preserve the tree used for [fork attribution](scripts/check-licenses.py). Verify the hosted matrix and downloaded files at the tested revision. Retain the previous verified bundle. Use physical hardware before making device-specific claims.

**Open distribution work** — Resolve the [vendor restrictions](THIRD-PARTY-NOTICES.md#vendor-api-inputs-requiring-distribution-review) through explicit permissions or replacement of restricted inputs. Check API classes, exports and generated indexes. Review corresponding source and relinking requirements for GlobalPlatformPro in the standalone CLI. Verify [license materials](THIRD-PARTY-NOTICES.md) against the final artifacts. Verify the published checksums against the tested revision and retain dependency records, compatibility notes and a rollback version. Review the [change log](CHANGELOG.md) and generate release notes against the previous published revision. Local per-target notes depend on build history and may cover a different interval.

Run the following checks throughout development. Make the complete results a release requirement.

- **Regression coverage** — Keep the four stable targets and GP combinations in CI. Check generated API differences, duplicate classes, unsupported stubs, legacy regressions and profile isolation. Test buffer boundaries, invalid offsets, wrong key types, short outputs, cleared keys and exception reasons.
- **Every preview change** — Use published test vectors for [FIPS 203](https://doi.org/10.6028/NIST.FIPS.203) and [FIPS 204](https://doi.org/10.6028/NIST.FIPS.204) where inputs are controllable. Cross-verify randomized signatures and compare recovered secrets through confirmation values. Avoid byte equality for independent random operations or relying solely on the same provider on both sides.
- **Reference run** — Build the same probe sources as JVM classes and converted, verified CAPs. Replay common APDU scripts against JCardRuntime and Oracle. Compare status words, explicit exception reasons, lengths and state transitions. Cover short and extended cases, repeated receive calls, long responses, insufficient Le and applets without ExtendedLength. Record SDK revision and skipped tests. Resolve discrepancies against the specification.
- **Release review** — Record a physical card run for any device-specific claim. Document unavailable readers and unresolved differences. Publish the coverage table, tested toolchains, known deviations, artifact provenance, migration examples and upstream base. Keep legacy artifacts available for rollback. Pin each preview revision until API and behavior differences have been reviewed.
