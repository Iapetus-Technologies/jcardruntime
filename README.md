# JCardRuntime

_Modified by JCardRuntime contributors in 2026._

JCardRuntime simulates the **Java Card runtime environment on a standard JVM**.
It builds on JCardEngine and uses the same execution model. You compile your
applet’s `.java` sources into `.class` files. The JVM runs those classes while
JCardRuntime provides Java Card APIs and simulates card behavior.

Use the library for automated tests, the CLI for virtual-reader sessions and
the Maven plugin for applet comment tracing. You can set breakpoints in applet
code and replay APDU commands without converting the applet after each edit.

**Can I run a CAP file?** The CLI accepts a classes directory, a JAR or a
`.cap` archive containing JVM classes under `APPLET-INF/classes/`. It can read
applet identifiers from CAP metadata. It does **not** execute converted Java
Card bytecode. A CAP containing only converted components cannot run here.

**Before deployment**, convert and verify the applet with the target SDK.
Replay the same APDU tests on a simulator that executes the converted CAP,
then on the intended physical card. See [what each test stage covers](notes/Simulator-Comparison.md#what-each-test-stage-covers).

The simulator defaults to **Java Card 3.0.5**.
Each card can target 3.0.4, 3.0.5, 3.1 or 3.2. These targets limit the API
available to class-file applets. Implementation is partial, especially for
3.1 and 3.2. The [PQC preview](#try-the-pqc-preview) requires explicit selection.

Compare [jCardSim, JCardEngine and JCardRuntime](notes/Simulator-Comparison.md) for development features, Java Card behavior and GlobalPlatform support.

See [what changed since JCardEngine and what’s next](ROADMAP.md#what-changed-since-jcardengine),
the [dated change log](CHANGELOG.md) and the [compatibility guide](notes/Compatibility.md).

See the [tool integration guide](notes/Tool-Integration.md) for IDE launches,
debugger attachment, session records and command events.
The [transaction guide](notes/Compatibility.md#persistent-transactions) explains rollback coverage and commit capacity.

Moving an existing 3.0.5 applet? See the [upstream applet results and migration guidance](notes/Simulator-Comparison.md#can-i-move-an-existing-305-applet) and [memory budget settings](notes/Compatibility.md#context-isolation-and-memory-budgets).

Use trusted development applets and synthetic card data. Applets run inside
your JVM. Keep private card profiles in `profiles/local/` and follow the
[credential checks](CONTRIBUTING.md#keeping-credentials-out-of-git) before sharing changes.

## Releases

See the [0.1.0 release checklist and coverage](ROADMAP.md#6-prepare-a-release) for the tested profiles, known limitations and migration examples.

The [release workflow](.github/workflows/robot.yml) publishes to
[GitHub Releases](https://github.com/Iapetus-Technologies/jcardruntime/releases)
after all four verification jobs pass. Download **`jcardruntime.jar`** for
the standalone CLI. Run `java -jar jcardruntime.jar --version` with JDK 17.

| Trigger | Result |
|---|---|
| Push to `main` | Updates the rolling [development prerelease](https://github.com/Iapetus-Technologies/jcardruntime/releases/tag/development) if the tested commit is still the branch tip. |
| Push a `vX.Y.Z` tag on a commit from `main` | Creates a permanent release using that Maven version. Existing published versions are left intact. |
| Pull request or manual verification | Runs checks without publishing. |

Each release includes the executable, library, thin CLI, Maven plugin, source
JARs, the pinned GlobalPlatformPro source JAR, a project source ZIP, license
materials, release notes and `SHA256SUMS`. After downloading the attached
assets, run `sha256sum -c SHA256SUMS` in their directory. The manifest covers
the named assets, excluding GitHub's automatic source archives. After publishing,
the workflow downloads the attached assets and compares their names and
contents with the tested release bundle. Check the workflow result before
adopting a build.

To rehearse a versioned release, use a clean checkout and a separate build
directory. The source ZIP preserves the committed Maven versions. Apply the
same version change as CI in the disposable copy. The following commands
stage local files without creating a tag or contacting GitHub Releases.

```sh
mkdir -p target
build=$(mktemp -d)
git archive HEAD | tar -x -C "$build"
(cd "$build" && python3 scripts/release.py --set-version v0.1.0 && ./mvnw -B clean install)
python3 scripts/release.py --stage v0.1.0 --inputs "$build"
(cd target/release-v0.1.0 && sha256sum -c SHA256SUMS && java -jar jcardruntime.jar --version)
```

The staging command refuses to overwrite a previous candidate. Keep the
verified release directory and its checksum manifest together for rollback.

**Distribution notice** — The executable and simulator include Oracle and
GlobalPlatform classes. [Redistribution rights and GlobalPlatformPro obligations](THIRD-PARTY-NOTICES.md#vendor-api-inputs-requiring-distribution-review)
remain unresolved. The Apache 2.0 project license does not grant rights to vendor
components. Review the applicable terms before building or redistributing.

## Build locally

Use JDK 17 and the checked-in Maven wrapper. The first build needs access to
Maven Central and the public, snapshot and vendor repositories at mvn.javacard.pro.

```sh
./mvnw -B clean install
java -jar tool/target/jcardruntime.jar --version
```

Check `./mvnw -v` to confirm which JDK Maven selected. Plain `make` runs
`clean verify` without editing versions. For the optional `make 17`, `make 21`
or `make 25` targets, set the corresponding `JAVA17`, `JAVA21` or `JAVA25`
to the JDK directory. They fall back to `JAVA_HOME`. The `ci` target requires JDK 25.

On Windows use `mvnw.cmd`. Use `clean verify` instead of `clean install` to run
the checks without installing artifacts in the local Maven repository.
After a successful install, run `./mvnw -o -Dslow.tests=true clean verify`
to check the cached build with slow tests enabled. The optional physical reader
test requires `PROBE_READER`.

The local build uses group `local.jcardruntime` and version `0.1.0-SNAPSHOT`.
CI verifies the build and exercises the packaged CLI.

| Module | Maven artifact | Use |
|---|---|---|
| Parent | `jcardruntime-parent` | Shared build configuration |
| Simulator | `jcardruntime` | Java library |
| Tool | `jcardruntime-cli` | Run the standalone `tool/target/jcardruntime.jar` |
| Maven plugin | `jcardruntime-maven-plugin` | [Record applet comments](notes/COMMENT-TRACE.md) |

For existing integrations, follow the [migration checklist](CHANGELOG.md#migration-checklist).
The default reader name is `JCardRuntime.Terminal`.

## Release notes beside each build

Maven writes `RELEASE-NOTES.txt` beside the JARs in `simulator/target/`,
`tool/target/` and `maven-plugin/target/` during `package`, including builds
that continue through `verify` or `install`. Each file lists the version,
UTC build time, revision, new or edited changelog lines and project commits
since the previous package of that artifact in this checkout. Tracked local
edits are flagged separately. Commit lists cover the whole project.

The first build shows the latest [changelog](CHANGELOG.md) entry. Without Git
history, the generator still compares changelog text. Baselines live in the
ignored `.build-history/` directory and survive `clean`. A module records its
baseline at packaging time, even if a later verification step fails.

Isolated verification writes a separate `target/verified.*/RELEASE-NOTES.txt`
for the three-JAR bundle. Its comparison starts at the last successful isolated
verification and advances only after the packaged checks and checksums succeed.

### Run existing jCardSim tests

For JUnit fixtures that expect `AIDUtil.select(AID)` to return bytes, run
`make jcardsim-compat` with JDK 17. This builds and tests
`tool/target/jcardruntime-jcardsim.jar` alongside the standard runtime.
See [supported simulator calls and classpath setup](notes/Tool-Integration.md#run-jcardsim-junit-fixtures).

## Verify the packaged simulator

With JDK 17, Git, Bash, GNU tar and Python 3, run the following from the repository root.

```sh
bash scripts/verify-isolated.sh
```

This copies the working versions of Git-tracked files into a temporary directory.
Stage new source files you want included. IDE-generated classes and untracked files
stay out of the build. The script runs a CI-mode clean install, tests the packaged
CLI and Maven plugin, then saves three JARs, license materials, SHA-256 hashes, dependency trees and
build metadata under a new `target/verified.*` directory. It leaves the normal
module output directories alone. Set `JCARDRUNTIME_REPO` to an absolute directory to
use a separate Maven dependency cache and local install destination.

The simulator Maven build writes to `simulator/target/runtime-classes` and
`simulator/target/runtime-test-classes`. Keep IDE output in a separate directory.
Maven unpacks SDK declarations and replaces selected bodies during
`process-classes`. An IDE that copies the original declarations later can
silently replace those bodies. The packaged checks compare both JARs with
the rewrite hashes and reject duplicate classes.

Run `bash scripts/compare-builds.sh` with an unchanged checkout to compare
two isolated runs using an empty then populated dependency cache. The script
retains the local cache under `target/comparison.*`. See the
[API inventory](notes/API-Inventory.md) and [Oracle comparison](notes/Independent-Verification.md#reference-run)
for the SDK pins, preview fixtures and side-by-side results.

To check an existing `./mvnw -B clean install` without rebuilding, run
`python3 scripts/verify-package.py`. Pass `--repo /absolute/path` if the build
used a custom Maven repository. The checks use a temporary consumer project and
a loopback reader on a dynamically allocated port. A second run uses the full
JDK's `jdk.jdi` module and a temporary debugger on IPv4 loopback. It stops in installation, pauses
a command for twice the idle timeout, resumes and reconnects the reader
without another power-up. A [standalone client](scripts/InterruptionProbe.java)
also interrupts a partial response and retries on the same session.
No physical reader is needed.

## Choose a Java Card target

After building, check installation without starting a reader. This runs the
applet's install method, so use trusted development classes only.

```sh
java -jar tool/target/jcardruntime.jar --jc-version 3.0.4 --check \
  --applet com.licel.jcardsim.samples.HelloWorldApplet --aid 010203040506 \
  simulator/target/runtime-test-classes
```

Replace `--check` with `--vsmartcard --events` for a virtual-reader session.
Use `--idle-ms 30000` for a 30-second idle timeout. The default is zero
(disabled). With a timeout set, command execution does not count as idle time.
The optional `jcardruntime` boolean marker requires `--simulator-marker` or
`withSimulatorMarker(true)`. The same opt-in also sets the mutable public static
boolean `jcardengine` used by some upstream samples. Installation, debugger attachment and transport
connection are separate events.

For the Java library, choose the target before creating a card.

```java
JavaCardEngine card = new JavaCardEngine.Builder()
        .withJavaCardVersion(JavaCardVersion.JC_3_1)
        .observeCommands(event -> System.err.printf("APDU %d SW=%04X%n",
                event.command(), event.statusWord()))
        .build();
```

Both types are in `pro.javacard.engine`. The optional observer runs synchronously.
Use it for read-only diagnostics and avoid calling back into the card.
Run `java -jar tool/target/jcardruntime.jar --capabilities` for the executable
digest and supported options. The CLI prints session and command records with
`--events`. See the [record format](notes/Tool-Integration.md#session-records)
and [transport interruption examples](notes/Compatibility.md#interrupted-transfers).
Memory figures are modeled allocation counts. The event omits command and response bodies.

| CLI target | Compile applets against | JCSystem.getVersion() | Example of enforced behavior |
|---|---|---|---|
| 3.0.4 | api_classic-3.0.4.jar | 0x0300 | Rejects SensitiveArrays and SHA3-256 factory requests |
| 3.0.5 | api_classic-3.0.5.jar | 0x0300 | Default. Allows SHA3-256, rejects KeyBuilder.getMemoryType |
| 3.1 or 3.1.0 | api_classic-3.1.0.jar | 0x0301 | Adds primitive array views, ByteBuffer, resources, counters, XEC, EdDSA and HKDF |
| 3.2 or 3.2.0 | api_classic-3.2.0.jar | 0x0302 | Adds channel encoding, byte-array memory reporting, intermediate SHA-256, TLS label expansion and configurable RSA |

Both newer profiles have [partial coverage](notes/Compatibility.md#stable-release-blockers).
For a stable 3.2 applet with four logical channels, add
`--jc-version 3.2 --expect-preview none --logical-channels 4` to the CLI.
In Java, call `withJavaCardVersion(JavaCardVersion.JC_3_2).withLogicalChannels(4)`
on the builder. The default is one basic channel. Use MANAGE CHANNEL to open
supplementary channels before selecting applets on them.

Use `card.javaCardVersion()` for the exact target. The reference JARs are
unpacked into `simulator/target/sdk/lib` from SDK 26.0 during the build.
Compile applets against just the matching reference API and required applet
dependencies. Keep reference stubs off the runtime classpath. The simulator
JAR contains a shared set of host classes, including some later members.
Using it as the applet compile API would hide source incompatibilities.

The [compatibility guide](notes/Compatibility.md) explains installation checks,
runtime restrictions and transaction behavior.

### Choose APDU buffer and receive settings

The default APDU buffer holds 261 bytes. Extended T=1 reads deliver one
254-byte block at a time. Configure the workspace with
`withApduBufferSize(4096)` or `--apdu-buffer-size 4096`. For samples that
need several blocks in a single receive call, also select
`withCoalescedT1Receives(true)` or `--t1-receive coalesced`.
The [integration guide](notes/Tool-Integration.md#configure-apdu-delivery)
covers profile settings, capability detection and the PQC launch example.

### Try the PQC preview

Select Java Card 3.2 and SDK 26.1 full preview together. The simulator supports
ML-KEM-512/768/1024 and ML-DSA-44/65/87 on JDK 17 and later. Classical DHKEM
requires a JDK 21+ provider. Run `--capabilities` to inspect the host. From a built checkout, compile and install the [probe](scripts/reference/pqc/Probe.java) with JDK 17 or later.

```sh
javac -proc:none -cp simulator/target/imports/preview.jar -d target/pilot scripts/reference/pqc/Probe.java
java -jar tool/target/jcardruntime.jar --jc-version 3.2 --enable-preview all \
  --check --applet reference.Probe --aid F00102030405 target/pilot
```

In Java use `new JavaCardEngine.Builder().withJavaCardVersion(JavaCardVersion.JC_3_2).withPreview(Preview.ALL).build()`.
The default is `Preview.NONE`. `Preview.FINAL` selects the final-preview declaration set
(`preview-final.jar`) and excludes PQC. All 3.2 selections report `0x0302`.
See [preview coverage](notes/Compatibility.md#preview-coverage) and the
[independent operation tests](notes/Independent-Verification.md#pqc-verification).

## Choose a GlobalPlatform applet API

See the [SCP11 roadmap](ROADMAP.md#scp11) for planned secure channel support.

Use `--gp-profile` independently of `--jc-version`. The default `current` preserves
existing behavior. Opt into `api-1.6` for core 1.6 and contactless 1.2 without
broker, or `api-1.8` for core 1.8, contactless 1.4 and broker 1.1 declarations.

```sh
java -jar tool/target/jcardruntime.jar --jc-version 3.0.5 --gp-profile api-1.6 --check \
  --applet com.licel.jcardsim.samples.HelloWorldApplet --aid 010203040506 \
  simulator/target/runtime-test-classes
```

In Java, use `withGlobalPlatformProfile(GlobalPlatformProfile.API_1_6)` on the
builder and `card.globalPlatformProfile()` to read the selection. Import
`pro.javacard.engine.globalplatform.GlobalPlatformProfile`.

The [GlobalPlatform profile matrix](notes/Compatibility.md#globalplatform-profiles)
lists the API checks and method limitations. Configure management behavior
separately through the card profile and secure channel settings.

## Simulate a card identity

Start with [the development profile](profiles/development.properties). It sets
a synthetic issuer AID and CPLC, limits Security Domain command data to 128
bytes and enables simulated GlobalPlatform 2.3.1 Card Data. To check that the
engine starts with those settings, run the following from the repository root.

```sh
java -jar tool/target/jcardruntime.jar --card-profile profiles/development.properties --check
```

Combine the settings with an applet check or a virtual reader session.

```sh
java -jar tool/target/jcardruntime.jar --card-profile profiles/development.properties \
  --jc-version 3.0.5 --gp-profile api-1.8 --scp scp03-s8 --check \
  --applet com.licel.jcardsim.samples.HelloWorldApplet --aid 010203040506 \
  simulator/target/runtime-test-classes
```

Java callers can load the file once and create independent engines.

```java
var settings = CardProfile.load(Path.of("profiles/development.properties"));
var engine = new JavaCardEngine.Builder()
        .withCardProfile(settings)
        .withSCP(new SCPConfig.SCP03(false))
        .build();
```

Import `java.nio.file.Path`, `pro.javacard.engine.JavaCardEngine` and
`CardProfile` and `SCPConfig` from `pro.javacard.engine.globalplatform`.
See [profile fields and defaults](notes/Compatibility.md#card-settings).
The advertised GP version is a simulated discovery response. Applet APIs
and management support remain independently limited.

## Dependencies and reference inputs

- GlobalPlatformPro is pinned to `26.11.29-20261129.202725-1` because later
  builds of that snapshot changed the API used by the key management tests.
  Keep the pin until updating the integration and tests together.
- Bouncy Castle arrives through GlobalPlatformPro. Inspect the resolved
  versions with `./mvnw -pl simulator dependency:tree -Dincludes=org.bouncycastle`.
- Optionally run `bash scripts/cache-jcdk.sh` to download the 26.1 SDK ZIP
  and the 3.0.5, 3.1.0, 3.2.0 and preview API JARs into the local Maven cache.
  This leaves the engine classpath unchanged. Use these inputs for [reference comparisons](notes/Independent-Verification.md).

## Project history and licensing

JCardRuntime maintains its own roadmap and release decisions. It descends from
[Martin Paljak’s JCardEngine at 7995b4f2](https://github.com/martinpaljak/JCardEngine/commit/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2),
which was based on [Licel jCardSim at aa60a02f](https://github.com/licel/jcardsim/commit/aa60a02f042c18211e4d0f0aef75f27b0e5cf873).
The repository starts with a source snapshot of that JCardEngine revision.
Its Git tree matches upstream. Earlier commits and their binaries stay in the
upstream history. We evaluate upstream changes individually.
See the [independent verification plan](notes/Independent-Verification.md)
for how jCardSim informs preview work.

The project retains the [Apache License 2.0](LICENSE). Individual files
carry their own notices, including [MIT](LICENSES/MIT.txt) test fixtures.
See [NOTICE](NOTICE) for upstream attribution and [third-party notices](THIRD-PARTY-NOTICES.md)
for artifact contents and outstanding redistribution reviews.

Follow the [contribution guidelines](CONTRIBUTING.md) when changing inherited files.
Run `make reuse` with REUSE 6.3.0 and a full clone including the baseline source tree. After packaging all modules, run the following checks.

```sh
./mvnw -B dependency:tree -DoutputFile=target/dependencies.txt
python3 scripts/check-licenses.py --packages
```

These checks compare the resolved module dependencies with the
[reviewed inventory](scripts/dependency-inventory.txt) and verify the license
materials inside the JARs. Build plugin dependencies require separate review.

Oracle and Java are trademarks of Oracle Corporation.
