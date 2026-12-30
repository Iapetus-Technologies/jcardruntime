# JCardRuntime change notes

This log starts at the JCardEngine revision from which this simulator was derived. Entries describe changes made here. The [roadmap summary](ROADMAP.md#what-changed-since-jcardengine) pairs completed improvements with remaining work.

## JCardEngine baseline · 29 November 2026

Upstream project [martinpaljak/JCardEngine](https://github.com/martinpaljak/JCardEngine), branch `next`, revision [7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2](https://github.com/martinpaljak/JCardEngine/commit/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2).

Inherited the JVM class-file simulator, Java Card Classic 3.0.5 build using SDK 26.0, ASM API transformation, CLI, Maven plugin and GlobalPlatform management implementation. SCP02 and SCP03 support, sample CAP conversion and virtual-reader transports already existed. JCardEngine records its own starting point as [Licel jCardSim aa60a02f](https://github.com/licel/jcardsim/commit/aa60a02f042c18211e4d0f0aef75f27b0e5cf873).

## Local scaffold · 21 December 2026

- Recorded the upstream baseline and established the independent project on `main`.
- Started local builds at `0.1.0-SNAPSHOT`. Removed inherited publishing destinations and configured verification on Linux JDK 17, 21 and 25 and Windows JDK 17.
- Pinned GlobalPlatformPro to `26.11.29-20261129.202725-1` to retain the key-management API used by the tests.
- Added an optional [SDK cache helper](scripts/cache-jcdk.sh) for 26.1 and the initial Java Card 3.2 plan. The simulator build still uses SDK 26.0.

## Simulator targets and developer sessions · 21 December 2026

### Java Card API and runtime

- Added per-engine targets 3.0.4, 3.0.5, 3.1 and 3.2 through `--jc-version` and the Java builder. Exposed the exact target separately from the major/minor word returned by `JCSystem.getVersion()`.
- Generated API indexes from the SDK and assembled simulator. Checked applet references and directly referenced bundled helpers. Added runtime checks for selected algorithm and key-type constants that Java compilers inline.
- Restored the no-argument `UserException` constructor, removed unintended public constructors and preserved declaration flags and exception metadata during proxy generation. Restricted later methods to their appropriate targets.
- Added limited 3.2 behavior for the byte-array available-memory query, basic logical channel encoding and intermediate digest support query. Array views, complete transaction rollback and the PQC preview remain unavailable. See the [API comparison](notes/Compatibility.md).
- Corrected APDU send bounds, handled extended expected lengths within Java Card short limits and rejected oversized incoming commands before narrowing their lengths.

### Development sessions and diagnostics

- Added local installation checks through `--check`, launch and applet identification, optional `--events` output and the Java `observeCommands` callback. Events include status, selected application, transaction depth, allocation counts and available exception details. They omit APDU bodies.
- Made the simulator marker opt-in and disabled idle timeout by default. Integrity-sensitive arrays report unsupported and SensitiveResult assertions raise a diagnostic.
- Serialized session activity and adjusted idle monitoring to avoid resetting the card during an executing or paused command.

### GlobalPlatform and card settings

- Added `--gp-profile` and `withGlobalPlatformProfile`. The `api-1.6` profile checks core 1.6 and contactless 1.2 without broker. The `api-1.8` profile checks core 1.8, contactless 1.4 and broker 1.1 declarations. Strict checks distinguish missing symbols from seven known unimplemented methods.
- Added immutable per-engine settings through `--card-profile` and `withCardProfile`, with a [synthetic example](profiles/development.properties). Configure the initial issuer AID, CPLC, CPLC visibility, ATR and Security Domain command limit. SELECT advertises the enforced limit. Ordinary applets retain their own limits.
- Added CLI selection of SCP02, SCP03 S8 and SCP03 S16. Optional simulated 2.3.1 Card Data reflects the selected SCP03 mode. The engine rejects generated discovery with SCP02. The advertised version describes the discovery response only. See [GlobalPlatform coverage](notes/Compatibility.md).

### Build and verification

- Resolved the two JDK 25 verification findings by copying exception metadata and explicitly masking memory-count bytes.
- Added generated API, Java Card target, GlobalPlatform profile and card identity regression tests. Updated legacy fixtures and simulator tests.
- Isolated Linux JDK 17 and 25 clean verification each ran 304 tests with 303 passes, zero failures and one hardware skip because `PROBE_READER` was unset. All 22 manual packaged CLI checks passed, including the four Java Card targets crossed with three GP API profiles.

## Standalone build · 21 December 2026

Established independent build coordinates, executable, reader identity and plugin prefix, preserving Java imports and Git history.

- Made plain `make` run wrapper verification and added packaged startup and applet checks to CI. Excluded local IDE session state from Git.
- Added the [roadmap](ROADMAP.md) and [independent verification plan](notes/Independent-Verification.md) with the jCardSim revision reviewed for guidance.
- Verified Linux JDK 17, 21 and 25 builds and a separate Maven plugin consumer.

## Packaged verification · 22 December 2026

- Pinned apdu4j, its JNA component and TLV. The simulator, CLI and Maven plugin matched byte for byte across three Linux JDK 17 builds, including a fresh dependency cache.
- Added [isolated verification](README.md#verify-the-packaged-simulator) with separate build outputs, dependency reports and checksums.
- Automated the CLI target matrix, negative compatibility checks, external Maven plugin consumer and loopback reader. Verified issuer selection, pause, 5 KiB transfers and transient reset.
- Updated CI to run packaged integration on Linux JDK 17 and summarize test counts without embedding raw command logs in the summary. Pinned checkout and Java setup actions and added a job timeout.

## Debugger and transaction boundaries · 22 December 2026

- Added a real JDI breakpoint to the packaged loopback test. The applet command thread paused for 1.5 seconds with a 750 ms idle timeout. The command resumed and subsequent APDUs succeeded. A new TCP connection with explicit power-up reset the transient counter. Immediate session release on disconnect remains unverified.
- Fixed unfinished transactions leaking out of `process()` and refused or exceptional `select()` calls. Normal process return with a pending transaction now yields `6F00` and discards pending response data. Explicit ISOException status words are preserved. The [later transaction update](#persistent-transactions-and-tool-integration--22-december-2026--unreleased) added rollback for supported persistent writes.
- Added tests for status, observer depth, subsequent commands, explicit commit and abort, reset and deselection. Linux JDK 17 and 25 each passed 305 tests with one hardware skip. The JDK 17 packaged checks passed, including the plugin consumer, debugger, reconnect and CLI matrix.

## JCardRuntime naming and documentation · 22 December 2026 · Unreleased

- Standardized the build, CLI, reader, configuration, CI scripts, fixtures and guides on JCardRuntime. The Java packages and `JavaCardEngine.Builder` remain stable.
- Consolidated the hardening, API, GlobalPlatform and build reviews and retired the original roadmap redirect. The [compatibility guide](notes/Compatibility.md) records current API differences and profile settings. The [README](README.md) covers build isolation and launch examples.
- Organized the [roadmap](ROADMAP.md) around lifecycle, rollback, context isolation, APDU handling, IDE sessions, reproducible builds, GlobalPlatform behavior, stable Java Card 3.1 and 3.2, and the separate 26.1 PQC preview. Each milestone identifies the tests or reference evidence needed.
- The isolated Linux JDK 17 build passed 305 tests with one physical-reader skip. The packaged CLI matrix, plugin consumer, virtual reader, debugger and three JAR checksum checks passed.

### Migration checklist

1. Run `./mvnw -B clean install`. Update consumers to group `local.jcardruntime` and the [current artifact IDs](README.md#build-locally) at `0.1.0-SNAPSHOT`. Use plugin prefix `jcardruntime` and rebuild traced applets with the matching plugin.
2. Update launch scripts to `tool/target/jcardruntime.jar`, reader filters to `JCardRuntime.Terminal` and isolated build cache settings to `JCARDRUNTIME_REPO`.
3. Move preferences and plugin properties to `jcardruntime.*`. Update any opt-in applet marker to `public static boolean jcardruntime` and enable it with `--simulator-marker` or `withSimulatorMarker(true)`.
4. Point custom API index readers at `META-INF/jcardruntime/`. Refresh IDE dependencies and rebuild downstream projects.

## Applet lifecycle · 22 December 2026 · Unreleased

- Made registration provisional until installation completes. A failed installation removes its own instance, preserves existing registrations and leaves single-holder privileges and the GlobalPlatform update counter unchanged.
- Abort pending transactions on installation and removal callbacks. The host reports unfinished callbacks and allows a fresh installation after removal.
- Clear deselect-scoped transient data after refused selection. Added [two-applet tests](simulator/src/test/java/com/licel/jcardsim/base/InstallationLifecycleTest.java) for retry, duplicate registration, same-package and separate-context removal, PIN validation, transient AES keys and reset.
- Linux JDK 17 and 25 each passed 308 tests with one physical-reader skip. The JDK 17 packaged CLI, plugin, virtual reader, reconnect, debugger and checksum checks passed.

## Simulator comparison · 22 December 2026

- Added a [three-way comparison](notes/Simulator-Comparison.md) of development features, Java Card behavior and GlobalPlatform coverage. The tables distinguish included features, optional builds, commercial modules and planned work.

## Persistent transactions and tool integration · 22 December 2026 · Unreleased

- Added per-card rollback for instrumented applet fields, array stores and atomic Util operations. Abort, reset and unfinished callbacks restore recorded values. Transient and non-atomic writes bypass the log.
- Added commit capacity accounting and atomic failure tests. Preserved APDU status words independently of applet rollback. Updated CLI version output and documented [coverage limits](notes/Compatibility.md#persistent-transactions).
- Linux JDK 17 and 25 each passed 310 tests with one physical-reader skip. The expanded transaction and lifecycle checks passed in a targeted JDK 17 run. Packaged CLI, plugin, virtual reader, debugger, reconnect and checksum checks passed.

## Applet context and memory ownership · 22 December 2026 · Unreleased

- Added optional `persistentBytes`, `resetBytes` and `deselectBytes` profile budgets for tracked arrays. Failed installation and deletion release instance allocations while retaining identified package and surviving applet data.
- Added context checks on instrumented array access and selected Util methods. Cached shareable calls reject a removed server. Added tests for private and global arrays, memory exhaustion, recovery, retained statics and unsupported sensitive operations.
- Extended the opt-in simulator marker to recognize the mutable field in the upstream JCardEngine HelloWorld applet. Added a [repeatable upstream probe](scripts/verify-upstream-applets.sh) and [migration results](notes/Simulator-Comparison.md#can-i-move-an-existing-305-applet).
- Linux JDK 17 and 25 each passed 314 tests with one reader skip. Verified the JDK 17 packaged CLI, debugger, plugin, virtual reader, checksums and four unchanged upstream sample sources compiled against the 3.0.5 API.

## Build release notes · 22 December 2026 · Unreleased

- Each Maven package now includes RELEASE-NOTES.txt beside its JARs. The file identifies the build and summarizes project changes since that artifact was last packaged locally.
- Isolated verification adds bundle notes after the CLI, plugin, virtual reader, debugger and checksum checks succeed. Ordinary builds and verified bundles keep separate histories across clean builds.

## Licensing and distribution checks · 23 December 2026 · Unreleased

- Preserved Apache 2.0 and upstream attribution, added modification notices to nine inherited files and documented contributor responsibilities.
- Included [NOTICE](NOTICE), [third-party terms](THIRD-PARTY-NOTICES.md) and license texts in binary and source JARs and in the checksummed verification bundle.
- Added CI checks for REUSE metadata, fork notices, dependency changes and packaged license materials. Vendor API redistribution and GlobalPlatformPro source and relinking reviews remain open.

## Repository publication checks · 23 December 2026 · Unreleased

- Clarified JVM execution, CAP archive support and the recommended deployment tests.
- Excluded private card profiles, credentials, traces, IDE state and binary artifacts from new Git additions.
- Added staged file and history scans with Gitleaks, including a card key detection rule. CI verifies the scanner download and disables checkout credential persistence.

## Roadmap review · 23 December 2026 · Unreleased

- Reconciled the [roadmap](ROADMAP.md) with current tests, packaged checks and remaining runtime and GlobalPlatform gaps. APDU interruption and recovery remain the next implementation step.
- Compared the 26.0 and 26.1 SDK API inventories and separated stable, final preview and full preview validation. Updated the [reference milestones](notes/Independent-Verification.md#reference-milestones).
- Separated source publication checks from binary release criteria.

## Development tool integration · 23 December 2026 · Unreleased

- Added a [tool integration guide](notes/Tool-Integration.md) for launching applets, attaching a debugger and interpreting simulator events in IDEs and test runners.

## Source distribution · 23 December 2026 · Unreleased

- Based public history on the upstream source tree and preserved its attribution. Fork modification checks use the same source tree without requiring historical binary archives.
- Documented embedded Oracle and GlobalPlatform classes and outstanding binary distribution permissions. Disabled shared Maven caching in CI.

## Public repository workflow · 23 December 2026 · Unreleased

- Documented the public contribution workflow from `main` and excluded Git bundles from new additions.
- Added a source history check to the local and CI publication scan. It detects merges that introduce another root commit.

## GitHub release automation · 23 December 2026

- Added a rolling development prerelease for successful pushes to `main` and permanent releases for `vX.Y.Z` tags. Pull requests and manual checks remain verification-only.
- Package the tested Linux JDK 17 JARs, sources, license materials, release notes and SHA-256 checksums. Include the matching GlobalPlatformPro source archive and disclose unresolved third-party rights.

## Development simulator phase 1 · 24 December 2026

- Added per-command T=0 and T=1 interruption controls, APDU error states, response discard and recovery tests. Checked no-chaining limits, original CLA chaining, repeated receives and short applet limits.
- Added CLI capability and session records, executable and applet digests, source locations and stale-input diagnostics. Preserved the command event format. The packaged debugger stops at installation and command processing. Reconnecting a vpcd peer resets the previous card session even without a power-up frame.
- Removed MAC, cryptogram, decrypted data and installation payload values from simulator logs. Suppressed development session key output from the test client.
- Reclaimed new persistent arrays on abort and added a [portable comparison vector](notes/Compatibility.md#transaction-comparison) for allocation, library writes, overlapping updates and capacity reporting.
- Enforced temporary reference storage rules, modeled global int arrays and extended shareable boundary checks to private objects and selected provider types. Implemented deferred reclamation of unreachable tracked arrays. Verified sensitive API diagnostics across callbacks and reset.
- Verified on Linux with JDK 17 and Maven 3.9.16. The isolated run passed 319 tests and skipped the physical-reader comparison. Packaged checks exercised all twelve CLI installation combinations, the trace plugin, debugger, loopback reader and interrupted transfer retry.

## Build and reference verification phase 2 · 24 December 2026

- Separated Maven simulator and test outputs from conventional IDE output. Added duplicate class checks, API rewrite fingerprints, wrapper checksums, SDK and export pins, and a comparison script for empty and populated dependency caches.
- Extended the packaged CLI matrix to selection, commands and reconnect for all twelve combinations. Added negative target checks, a consumer path containing spaces, separate helper JAR validation and simultaneous 3.0.4 and 3.0.5 factory tests.
- Added the [per-target inventory](notes/API-Inventory.md) for SDKs 26.0 and 26.1. Restored the declared SystemException on the 3.2 byte-array memory query. Existing 3.0.5 behavior remains the default.
- Added a JDK 25 conversion and verification job for the three SDK 26.1 API variants. The [local reference job](notes/Independent-Verification.md#reference-run) compares a stable CAP on Oracle Simulator with the same applet classes on JCardRuntime.
- Updated simulator and CLI code for the JDK 25 checks. Helper lookup avoids URL address resolution and source diagnostics handle paths without a filename.

## Phase 3 · 24 December 2026

- Added opt-in SDK 26.1 final and full preview profiles on Java Card 3.2, matching CLI and library settings, capability and session metadata, pinned API indexes and tests for symbolic references and inlined identifiers. Java Card 3.0.5 remains the default.
- Added a [byte-array view pilot](notes/Compatibility.md#preview-coverage) for 3.1 and 3.2. Instrumented applets share backing storage across views, including overlapping Util copies, transaction rollback and recipient-context access.
- Implemented persistent ML-KEM-768 and ML-DSA-65 preview keys using Bouncy Castle 1.87. Added decapsulation, signing, verification, seed expansion and external μ tests.
- Ran the [same multi-APDU probe](notes/Independent-Verification.md#pqc-verification) on JCardRuntime and Oracle Simulator 26.1 with independent JDK 25 confirmation and signature verification. Refreshed the declaration inventory and recorded the remaining work in [sections 4 and 5](ROADMAP.md#4-expand-stable-java-card-31-and-32-coverage).
- Checked ML-KEM-768 public encoding against NIST ACVP case 26 on both simulators. Linux JDK 17 and 25 CI runs each passed 327 tests and skipped the physical reader case.

## Phase 4 · 24 December 2026

- Expanded the partial stable 3.1 and 3.2 profiles. Added [declaration changes by target](notes/API-Inventory.md#stable-release-checks) and [tested variants and release blockers](notes/Compatibility.md#stable-release-blockers). Java Card 3.0.5 with one basic channel remains the default.
- Added 1–20 logical channels, MANAGE CHANNEL, per-channel selection, MultiSelectable callbacks and cleanup on final deselection. Exposed channel counts and preview expectations through the [launch contract](notes/Tool-Integration.md).
- Added boolean, short and integer views, shared ByteBuffer storage, read-only packaged resources, monotonic counters, duration arithmetic, configurable uptime and selected X.509 parser callbacks.
- Added X25519 and X448 agreement, Ed25519 and Ed448 signatures, selected seeded key generation, generic secrets, HKDF, TLS 1.3 label expansion, intermediate SHA-256, configurable OAEP and PSS and the external-access random factory.
- Compared seven responses per stable build with [Oracle Simulator 26.1](notes/Independent-Verification.md#reference-run). Both engines restored the view write and preserved the counter increment after abort. Linux JDK 17 and 25 each passed 340 simulator tests and skipped the physical-reader test.

## Phase 5 · 24 December 2026

- Expanded the opt-in SDK 26.1 preview to ML-KEM-512/768/1024 and ML-DSA-44/65/87. Added both KEM directions, combined mode, seed expansion, encoded public keys and generic and AES secret outputs. Added ML-DSA contexts, multipart signing and verification, external μ and OneShot tests.
- Added KeyPair generation from matching PQC keys, transactional storage, transient lifetimes and end-offset reporting for encoded keys. Tested abort, interruption, reset, clearing and regeneration.
- Added DHKEM for P-256, P-384, P-521, X25519 and X448 on JDK 21 and 25. Updated CLI capabilities and the [tool integration guide](notes/Tool-Integration.md). Documented [preview coverage](notes/Compatibility.md#preview-coverage), including unavailable BDH and ECSDSA operations.
- [Verified all six parameter sets](notes/Independent-Verification.md#pqc-verification) on JCardRuntime and Oracle Simulator 26.1 with a separate JDK 25 client. Recorded seed and expanded key measurements. JDK 17 and 25 each passed 346 simulator tests and skipped the physical reader.
- Added [SCP11](ROADMAP.md#scp11) to the GlobalPlatform roadmap after the existing secure channel regression work. Current SCP02 and SCP03 selections are unchanged.

## Phase 6 · 24 December 2026

- Prepared the [0.1.0 development release candidate](ROADMAP.md#6-prepare-a-release). Linux JDK 17, 21 and 25 each passed 346 tests and skipped the physical reader. Repeated clean JDK 17 builds produced identical JARs. Rechecked all twelve stable profiles and the [upstream migration examples](notes/Simulator-Comparison.md#can-i-move-an-existing-305-applet).
- Expanded the Oracle 26.1 comparison to twelve commands per stable fixture, including segmented echo, insufficient Le, an APDU exception reason, extended-length rejection and recovery.
- Added [independent preview tests](notes/Independent-Verification.md#independent-preview-vectors). Verified 18 NIST signatures with contexts or external μ and rejected 18 altered signatures. Confirmed DHKEM in both directions on all five curves with PyHPKE. Added negative tests for key types, offsets, short outputs and clearing.
- Added local versioned release staging and automatic comparison of downloaded GitHub assets with the tested bundle. Rolling release notes use the preceding development revision when it advances. Recorded rollback and distribution checks.

## Configurable APDU delivery · 25 December 2026

- Added per-card APDU buffer capacity, T=1 input block size and optional coalesced extended reads. Existing cards retain 261-byte buffers and segmented 254-byte T=1 input.
- Added [builder, profile and CLI settings](notes/Tool-Integration.md#configure-apdu-delivery), capability discovery, session reporting and integration guidance for PQC applets.
- Tested buffer limits, profile overrides, transport isolation, multi-read transfers, interruption recovery and packaged CLI settings.

## Local jCardSim test compatibility · 29 December 2026

- Added direct simulator and Smart Card I/O calls, raw install buffers and legacy byte and AID helpers for JUnit fixtures.
- Added an [optional test JAR](notes/Tool-Integration.md#legacy-select-return-type) for sources expecting SELECT bytes while retaining the standard apdu4j API.

## Object deletion and live keys · 29 December 2026

- Preserve key components and shared EC domain parameters when an applet requests object deletion. Follow both keys held by a reachable key pair.
- Retain the built-in Contactless Registry Service applet’s paging buffers during reclamation.
- Added tests for persistent and transient AES keys, EC keys generated after a deletion request, reselection and reclamation after the last reference is dropped.
