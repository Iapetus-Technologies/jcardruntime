# JCardRuntime roadmap

JCardRuntime runs JVM class files for Java Card applet development and IDE debugging. See the [compatibility guide](notes/Compatibility.md) for current behavior and limitations.

## What changed since JCardEngine

The [JCardEngine baseline](CHANGELOG.md#jcardengine-baseline--29-november-2026) already provided a Java Card 3.0.5 simulator, CLI, trace plugin, virtual readers and GlobalPlatform management with SCP02 and SCP03.

As of 23 December 2026, the completed changes below are available in the development build. The [change log](CHANGELOG.md) gives the dated history and test results. The numbered milestones below describe remaining work.

| Area | Completed since the fork | Remaining work |
|---|---|---|
| Java Card APIs | Added [per-card target selection](README.md#choose-a-java-card-target) for 3.0.4, 3.0.5, 3.1 and 3.2, installation checks and selected newer methods. The default remains 3.0.5. | Expand partial 3.1 and 3.2 support and verify declarations and behavior on all four targets. |
| APDUs | Corrected send bounds and extended length handling. Verified a 5 KiB echo through the packaged virtual reader. | **Next up** — interrupt transfers, test chaining and verify recovery on the next command. |
| Applet lifecycle | Fixed cleanup after failed registration and refused selection. Tested [retry, removal and transient state](notes/Compatibility.md#installation-and-ownership). | Verify selection and deselection across multiple logical channels. |
| Transactions | Added [rollback and commit capacity tracking](notes/Compatibility.md#persistent-transactions) for instrumented fields, array writes and supported atomic operations. | Verify object lifetime, library writes and overlapping atomic and non-atomic updates. |
| Context and memory | Added [array ownership checks and configurable memory budgets](notes/Compatibility.md#context-isolation-and-memory-budgets). Stale shareable calls now fail after server removal. | Extend ownership checks and verify reclamation of retained package data. |
| GlobalPlatform | Added [applet API profiles](notes/Compatibility.md#globalplatform-profiles), card settings, CLI secure channel selection and optional 2.3.1 discovery. | Verify management behavior separately from discovery and implement missing API methods. |
| Development tools | Added installation checks, command events and configurable idle timeouts. Verified breakpoint, resume and reconnect behavior. | Add versioned capabilities and session events for [tool integrations](notes/Tool-Integration.md). |
| PQC preview | Compared SDK inputs and [tested rejection of a preview target](simulator/src/test/java/pro/javacard/engine/JavaCardVersionTest.java). | Implement explicit preview selection and independently verify ML-KEM and ML-DSA. |
| Builds and distribution | Added [isolated verification](README.md#verify-the-packaged-simulator), the 12-combination CLI installation test, license and secret scans, and [automated releases](README.md#releases). | Extend the matrix to APDU execution and resolve [binary redistribution rights](THIRD-PARTY-NOTICES.md#vendor-api-inputs-requiring-distribution-review). |

**Order of work** — Start with APDU recovery in section 1. Run build and reference work in section 2 alongside it. Use the API inventory and reference fixtures to guide stable implementation. The section 3 pilot needs both the transport tests and reference setup. Stable releases can proceed independently of the preview. Apply section 6 to each publication, including the first source push.

## 1. Improve the development simulator

[Installation and ownership tests](simulator/src/test/java/com/licel/jcardsim/base/InstallationLifecycleTest.java) cover registration failures, retry, selection, uninstall, reset and the lifetime of PIN validation and transient AES keys. The [compatibility guide](notes/Compatibility.md#installation-and-ownership) describes the current boundaries.

[Persistent transaction tests](simulator/src/test/java/com/licel/jcardsim/base/PersistentTransactionTest.java) now cover first-write rollback, commit capacity, atomic and non-atomic operations, callback failures and reset. See [transaction coverage](notes/Compatibility.md#persistent-transactions) for the current limits.

[Context and memory tests](simulator/src/test/java/com/licel/jcardsim/base/ContextMemoryTest.java) cover private and global array access, stale shareable references, configured budgets, lifecycle cleanup, retained statics and sensitive API diagnostics. [Upstream applet probes](notes/Simulator-Comparison.md#can-i-move-an-existing-305-applet) check basic 3.0.5 migration.

[Extended case tests](simulator/src/test/java/com/licel/jcardsim/base/ApduExtendedCasesTest.java) exercise short and extended lengths and malformed inputs. [Exception tests](simulator/src/test/java/com/licel/jcardsim/base/AppletProcessExceptionTest.java) exercise applet-thrown transport exceptions. The [packaged probe](scripts/verify-package.py) echoes up to 5 KiB. The next tests must interrupt an actual transfer at a controlled point.

| Priority | Work | Acceptance evidence |
|---|---|---|
| 1 | APDU handling | Distinguish ISO command chaining, segmented buffer reads and transport block chaining. Exercise short and extended cases with and without `ExtendedLength`, repeated receives, insufficient Le and `setOutgoingNoChaining`. Model missing T=0 GET RESPONSE or reissue and T=1 abort. Check the exception or status, discarded output, transaction cleanup and next valid command after each interruption. |
| 2 | IDE sessions | Keep `jcard.event.v1` compatible. Add versioned capability and session records with target, profiles, runtime revision and applet identity. Keep payloads and keys out of events. Audit verbose secure-channel logging for plaintext before sharing traces. Document launch arguments and event order for attach, installation, reader connection, reset and shutdown. Verify install and command breakpoints, stale class and source diagnostics, rapid restart, disconnect and reconnect without power-up, and isolation between sessions. |
| 3 | Transaction coverage | Compare new object lifetime, library writes, overlapping non-atomic updates and buffer accounting with reference runs. Extend supported paths and report any remaining differences. |
| 4 | Further context coverage | Expand object and provider ownership checks, global-reference storage rules, object deletion reporting and retained package data reclamation. Exercise SensitiveResult lifetime and unsupported SensitiveArrays paths across callbacks and reset. |

**Milestone** — A standalone test client can identify the exact applet, target, profile and source location, pause and resume a command, and recover from an interrupted transfer in a fresh or continuing session. Verify the launch sequence with the [tool integration guide](notes/Tool-Integration.md). Document every remaining behavioral gap in the compatibility guide.

## 2. Verify builds and reference inputs

**Already configured** — [CI](.github/workflows/robot.yml) targets Linux JDK 17, 21 and 25 and Windows JDK 17. Linux JDK 17 additionally runs the packaged consumer, trace plugin, debugger, reader and twelve CLI installation combinations (four Java Card targets × three GP profiles). CI records test summaries. [Isolated verification](scripts/verify-isolated.sh) builds from tracked files and checks release notes, dependencies and packaged notices. Record actual CI outcomes and skipped cases for each candidate.

**Remaining work**

- Repeat [isolated verification](README.md#verify-the-packaged-simulator) with fresh and warm dependency caches. Compare artifact hashes, SDK inputs, dependency trees and skips across runs. Keep a separate result for the upstream baseline.
- Identify how IDE compilation can overwrite generated classes. Separate IDE and Maven outputs and detect SDK stubs and duplicate classes in packaged artifacts. Check wrapper distribution hashes and retain permitted copies of pinned vendor inputs.
- Extend the [packaged checks](scripts/verify-package.py) beyond installation. Select the applet and run an APDU in each combination. Retain the existing negative GP checks and default startup test. Add negative Java Card target tests and paths containing spaces in a clean consumer. Repeat the [upstream migration probe](scripts/verify-upstream-applets.sh) on release candidates.
- Prepare an independent [Oracle 26.1 Tools and Simulator](https://docs.oracle.com/en/java/javacard/3.2/simnotes/index.html) job on JDK 25. Pin SDK, API and export file hashes. Check the [cache helper](scripts/cache-jcdk.sh) inputs against the full SDK ZIP, including 3.0.4 and the final preview. Compile stable, final preview and full preview fixtures separately. Convert and verify the reference CAP with the matching preview selection (`-enable-preview final` for BDH and ECSDSA, `-enable-preview all` for the full set including PQC). Compare a minimal applet with the JDK 17 engine using the [verification plan](notes/Independent-Verification.md).

**Milestone** — Repeatable packages pass the external consumer, plugin, virtual reader and [debugger probe](scripts/BreakpointProbe.java). Record the tested toolchains, inputs and comparison results. Publish the initial per-target differences from the inventory below.

### API inventory for all stages

The [build](pom.xml) pins SDK 26.0. The table counts `.class` entries, including nested types, in each SDK ZIP’s `lib/api_classic-*.jar`. These counts help detect input mistakes. They do not measure implementation coverage.

| API input | SDK 26.0 | SDK 26.1 |
|---|---:|---:|
| 3.0.4 | 99 | 99 |
| 3.0.5 | 122 | 122 |
| 3.1.0 | 163 | 163 |
| 3.2.0 | 165 | 165 |
| preview-final | 166 | 166 |
| preview | 166 | 175 |

1. Extend [GeneratedApiTest](simulator/src/test/java/pro/javacard/engine/GeneratedApiTest.java) beyond the [3.0.5 baseline and six host additions](notes/Compatibility.md#java-card-api-checks). Diff classes, hierarchy, visibility, signatures, constants, exception declarations and package exports for each target and SDK revision. Record changes to existing types even when counts match.
2. For each difference, record the specification reference, mandatory or optional status, first target, implementation, positive and negative fixture, result and remaining limitation. Distinguish missing declarations, unsupported implementations and unverified behavior. Publish the results with the compatibility guide.
3. Compile against matching APIs. Test newer references from helpers, separate dependencies and inlined factory selectors. Run two differently configured engines concurrently. Exercise the 3.0.4 to 3.0.5 boundary even though both report `0x0300`. Preserve a working 3.0.5 migration path.

## Parallel work on GlobalPlatform

1. Build a 2.3.1 management profile alongside the [applet API profiles](notes/Compatibility.md#globalplatform-profiles). Compare lifecycle transitions, privileges, registry formats, denied commands and discovery with sanitized APDU transcripts tied to card model and firmware.
2. Compare the contactless 1.4.2 specification with the 1.4 package in the build. Address the [two core and five contactless placeholders](notes/Compatibility.md#globalplatform-profiles). Test broker, interface, card information, ATR and unsupported operations individually. Keep explicit rejections until each contract is implemented.
3. Exercise wrapped command limits in [SCP02](simulator/src/main/java/pro/javacard/engine/globalplatform/SCP02SecureChannel.java) and [SCP03](simulator/src/main/java/pro/javacard/engine/globalplatform/SCP03SecureChannel.java), including S8 and S16. Verify short and extended lengths, rejection without truncation and recovery. Check [security domain](simulator/src/main/java/pro/javacard/engine/globalplatform/SecurityDomainApplet.java) activation warnings, privilege changes, registry updates and explicit handling of unsupported delegated management and tokens.
4. Add 2.2.1 and [2.4](https://globalplatform.org/specs-library/) behavior profiles as reference evidence becomes available. Test SCP02 rejection for 2.4, key purposes and audit changes. Verify the default management workflow with every profile change.

**Milestone** — Select and report management behavior independently of applet API, discovery and secure channel. Reject incompatible combinations with a diagnostic. Publish command-level results per profile and preserve the current defaults.

## 3. Pilot array views and the PQC preview

Run one applet using ML-KEM-768 and ML-DSA-65 on the development engine and Oracle reference simulator. The stable target must reject preview references. In parallel, determine whether JVM instrumentation can enforce Java Card array views. These experiments set the scope for the first compatibility claim.

- **API boundary.** Use an existing 3.2 method as a control and add a preview factory behind explicit selection. Reject preview references on all stable targets and PQC references on the final preview. Test both symbolic references and inlined algorithm identifiers. Check method descriptors, nested classes, constants and package visibility against the selected API. Test stable and preview compilation, loading and invocation independently.
- **Provider.** Start from the [resolved Bouncy Castle 1.87 dependencies](scripts/dependency-inventory.txt) and test a pinned candidate behind a narrow Java-only adapter. Require final FIPS encodings, seed and expanded private keys, original-message signing and external μ support. Check the provider against existing GP dependencies. If an operation lacks public provider support, record a gap and evaluate another maintained implementation. Avoid custom cryptography or reliance on private provider internals.
- **Transport and PQC.** Use one probe applet to generate keys, export public data, decapsulate a host ciphertext and sign a message. Confirm the shared secret through a test confirmation value and verify the signature independently. Repeat with the Oracle build of the same source. Include an imported test seed and multi-buffer transfers.
- **Array views.** Prototype [JCSystem.makeArrayView](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/JCSystem.html) with overlapping views, direct indexing, array length, bulk copies and access across contexts. Evaluate instrumentation in IsolatingClassReloader plus runtime helpers for API calls. Verify aliasing and array typing.

**Milestone** — Demonstrate both PQC operations and negative profile tests. Record a viable view design or explicitly limit the first release to a documented subset. Re-estimate after these experiments.

## 4. Expand stable Java Card 3.1 and 3.2 coverage

Establish the 3.1 baseline before claiming 3.2 coverage for inherited features. For each workstream, test the first supported target and rejection on the preceding target. Use the inventory to identify additional changes.

| Workstream | Scope and evidence |
|---|---|
| Framework and runtime | Cover logical channel configuration and encoding, MANAGE CHANNEL, per-channel selection, `MultiSelectable` callbacks, last-channel deselection, available-memory reporting, sharing, transient lifetime, transactions, reset and deselection. Exercise two applets in different contexts and direct and bulk array access. Verify read-only, write-only and read/write views. |
| Buffers and optional interfaces | Exercise ByteBuffer position, limit, byte order, aliasing, read-only behavior and bounds exceptions. Inventory event registration, dispatch and serial communication APIs. Report capabilities and unsupported hardware-dependent behavior. |
| Resources | Map packaged applet resources to immutable, package-scoped data with the specified access API. Verify ownership, offsets, lengths and missing resources. Measure memory usage. |
| Security services | Prioritize optional packages by applet demand. Test certificate parser callbacks and field ranges, counter widths up to eight bytes, overflow and rollback rules, and time arithmetic with an injectable uptime source. Document what persists across reset versus process restart. |
| Cryptography | Cover named parameters, XEC and EdDSA variants, seeded generation, generic secret keys, derivation and OneShot variants including HKDF-Expand-Label where applicable, intermediate digests, configurable OAEP/PSS and external-access random generation. Inventory SM algorithms, FRP256v1, AES modes, ISO9796 trailers and biometric changes against the specs. Publish support by variant. |
| Tooling | Keep library and CLI target selection aligned with test fixtures. Verify trace metadata against the selected applet build. The Maven plugin records comments. Document the launch contract for IDEs and test runners. Check the requested preview against the actual runtime and report mismatches before installation. Verify converter and verifier compatibility separately from JVM execution. |

**Milestone** — Every mandatory change has a passing behavior test or a visible release blocker. Optional features are identified as supported, unsupported or unverified. A partial release lists exact gaps.

## 5. Expand the 26.1 preview

Track BDH and ECSDSA separately under Oracle’s final preview. Test their availability in both preview selections and rejection on stable targets. Report the implemented subset for each selection.

Expand the section 3 probe against the [PQC key factory](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/security/pqc/PQCKeyFactory.html), [KEM API](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/crypto/kem/KEM.html) and [Signature API](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/security/Signature.html).

| Feature | Required coverage for the stated preview scope |
|---|---|
| Module-lattice keys | ML-KEM-512/768/1024 and ML-DSA-44/65/87. Test PQCKeyFactory and legacy KeyPair generation, private seed and expanded representations, public derivation, EncodableKey import/export, initialized state, clearing and regeneration. Exercise transaction abort, interruption and reset according to each contract. |
| ML-KEM | Test encapsulation, decapsulation, combined mode and MODE_EXPAND. Check returned interfaces, correct output lengths, supported key forms and interoperability in both directions. Preserve provider implicit rejection behavior for invalid same-length ciphertexts. Test API length errors separately. |
| ML-DSA | Test all four combinations of original message or external 64-byte μ and ordinary or seed-expanding operation. Use the specified null digest and padding selectors. Cover Signature and applicable OneShot operations, context handling, initialization, reuse, multipart restrictions and verification failure. External μ is distinct from a general prehash mode. |
| DHKEM | Oracle includes this classical mechanism in the same preview. Schedule P-256, P-384, P-521, X25519 and X448 after ML-KEM. Check legacy EC and XEC forms where allowed. Report coverage per curve. |

Use disposable test keys. Clear owned mutable material and invalidate cached expansions on replacement, clear and applicable lifecycle events. Avoid secret-bearing traces and fixtures. Document JVM and provider limits on guaranteed erasure. Measure peak memory and latency for each representation and the largest parameter sets.

**Milestone** — All six ML-KEM and ML-DSA parameter sets pass the claimed operations with independent verification. Publish separate status for DHKEM and any outstanding preview variants.

## 6. Prepare a release

**Before publishing source** — Review [credential checks](CONTRIBUTING.md#keeping-credentials-out-of-git), author email visibility and the refs intended for publication. Verify that the public source snapshot excludes historical JARs and that no merge restores that ancestry. Run the history scan before pushing and verify GitHub push protection and branch settings. Preserve attribution and ensure the baseline needed by the [fork notice check](scripts/check-licenses.py) remains available.

**Open distribution work** — Resolve the [vendor restrictions](THIRD-PARTY-NOTICES.md#vendor-api-inputs-requiring-distribution-review) through explicit permissions or replacement of restricted inputs. Check API classes, exports and generated indexes. Review corresponding source and relinking requirements for GlobalPlatformPro in the standalone CLI. Verify [license materials](THIRD-PARTY-NOTICES.md) against the final artifacts. Verify the published checksums against the tested revision and retain dependency records, compatibility notes and a rollback version. Review the [change log](CHANGELOG.md) and generate release notes against the previous published revision. Local per-target notes depend on build history and may cover a different interval.

Run the following checks throughout development. Make the complete results a release requirement.

- **Regression coverage** — Keep the four stable targets and GP combinations in CI. Check generated API differences, duplicate classes, unsupported stubs, legacy regressions and profile isolation. Test buffer boundaries, invalid offsets, wrong key types, short outputs, cleared keys and exception reasons.
- **Every preview change** — Use published test vectors for [FIPS 203](https://doi.org/10.6028/NIST.FIPS.203) and [FIPS 204](https://doi.org/10.6028/NIST.FIPS.204) where inputs are controllable. Cross-verify randomized signatures and compare recovered secrets through confirmation values. Avoid byte equality for independent random operations or relying solely on the same provider on both sides.
- **Reference run** — Build the same probe sources as JVM classes and converted, verified CAPs. Replay common APDU scripts against JCardRuntime and Oracle. Compare status words, explicit exception reasons, lengths and state transitions. Cover short and extended cases, repeated receive calls, long responses, insufficient Le and applets without ExtendedLength. Record SDK revision and skipped tests. Resolve discrepancies against the specification.
- **Release review** — Record a physical card run for any device-specific claim. Document unavailable readers and unresolved differences. Publish the coverage table, tested toolchains, known deviations, artifact provenance, migration examples and upstream base. Keep legacy artifacts available for rollback. Pin each preview revision until API and behavior differences have been reviewed.
