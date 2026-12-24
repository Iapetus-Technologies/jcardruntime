# Choosing a Java Card development simulator

All three projects run applet classes on the JVM. This comparison focuses on what you can test during development, how you select an API and which card behaviors the simulator enforces.

- **Choose jCardSim** for embedded JUnit tests, APDU scripts or experiments with ML-KEM and ML-DSA today. Its PQC build is a separate choice. Budget separately for GlobalPlatform if you need it.
- **Choose JCardEngine** for a Java Card 3.0.5 workflow that needs integrated GlobalPlatform management, virtual readers and applet tracing, particularly if you already use its build and tooling.
- **Choose JCardRuntime** to test the same applet against several API boundaries, run all six ML-KEM and ML-DSA parameter sets with integrated GlobalPlatform management, reproduce card settings or debug long-running APDUs in an IDE. Check the required methods first. The 3.1 and 3.2 targets have partial implementations.

## What each test stage covers

All three projects execute JVM bytecode. JCardEngine provides the runtime,
GlobalPlatform management and reader integrations that JCardRuntime inherited.
Both CLIs can open a CAP archive and load embedded `.class` files from
`APPLET-INF/classes/`. See the [JCardEngine loader](https://github.com/martinpaljak/JCardEngine/blob/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2/tool/src/main/java/pro/javacard/engine/tool/AppletClassLoader.java)
and the [JCardRuntime loader](../tool/src/main/java/pro/javacard/engine/tool/AppletClassLoader.java).

| Stage | What to check |
|---|---|
| JVM runtime simulator | Step through applet logic, test APDU responses and exercise host software against a virtual reader. |
| Target SDK converter and verifier | Check that the compiled classes convert successfully and the resulting CAP passes verification with the intended export files. |
| Java Card VM simulator that executes CAP bytecode | Load and install the converted package. Replay the same commands against the code you plan to deploy. |
| Target physical card | Confirm installation under the issuer’s policies, available memory, supported algorithms, timing and behavior across power cycles. |

For example, a successful `--check` means JCardRuntime could install the applet
class under the selected settings. It cannot establish that the target card
will accept the CAP. Carry the same test inputs, expected response bytes and
status words through each execution stage to make differences easy to isolate.

## Scope and evidence

Snapshot reviewed on 22 December 2026. The columns refer to [Licel jCardSim at e5bafab3](https://github.com/licel/jcardsim/tree/e5bafab3f5d393e2b74fd48772ccf73615868930), [Martin Paljak’s JCardEngine at 7995b4f2](https://github.com/martinpaljak/JCardEngine/tree/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2) and the JCardRuntime development build updated on 24 December 2026. JCardEngine is the upstream baseline for JCardRuntime. The two projects share much of their implementation.

The compliance tables describe **individual requirements and observed limitations**. They are a source and test review, with local JCardRuntime tests and a separate [transaction comparison](Compatibility.md#transaction-comparison) using a jCardSim 3.0.5 binary. No common conformance suite was run across the three projects. **Unverified** means the available evidence did not establish behavior. **Declarations** identify available API symbols. They do not establish that a method works. **Planned** features are outside the reviewed build.

## Feature comparison

| Development task | jCardSim | JCardEngine | JCardRuntime |
|---|---|---|---|
| Embed in a Java test | `CardSimulator` and `Simulator`, JUnit examples | `JavaCardEngine.Builder` and APDU sessions | Same builder with per-card settings and an optional command observer |
| Run from the command line | `APDUScriptTool` replays APDU scripts | Install an applet and start a reader or server | Adds `--check`, `--capabilities`, applet digest checks and versioned session records |
| Connect a reader or host | Smart Card I/O, VSmartCard, BixVReader and Java remote client | Smart Card I/O, VSmartCard and JCSDK server | Same transports with configurable card identity |
| Debug a paused command | In-process IDE debugging. Remote timeout behavior unverified | In-process debugging. VSmartCard CLI requests a one-second timeout | Configurable idle timeout, disabled by default. Packaged debugger test stops at installation and command processing, resumes and reconnects without power-up |
| Trace applet execution | JVM debugger and APDU scripts | Maven plugin records source comments for filtered runtime logging | Same comment tracing plus `--events` and Java command metadata |
| Retain state between runs | Optional file-backed `PersistentSimulatorRuntime` | In-memory engine. File-backed equivalent unverified | In-memory engine. A profile supplies startup settings, not a saved applet heap |
| Test multiple target APIs | Choose Classic or preview at build time | Fixed Classic build | Select Java Card and GP applet APIs independently per engine |
| Reproduce a card configuration | Reader settings and simulator configuration | Builder settings including secure channel and adapter ATR | Reusable properties file for issuer AID, CPLC, ATR, command size and discovery |

**Feature evidence.** See the jCardSim [usage guide](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/README.md), [remote adapters](https://github.com/licel/jcardsim/tree/e5bafab3f5d393e2b74fd48772ccf73615868930/src/main/java/com/licel/jcardsim/remote) and [persistence implementation](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/src/main/java/com/licel/jcardsim/base/PersistentSimulatorRuntime.java), the JCardEngine [CLI](https://github.com/martinpaljak/JCardEngine/blob/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2/tool/src/main/java/pro/javacard/engine/tool/JCardTool.java) and [trace guide](https://github.com/martinpaljak/JCardEngine/blob/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2/notes/COMMENT-TRACE.md), and the JCardRuntime [packaged checks](../scripts/verify-package.py) and [launch examples](../README.md).

## Java Card compliance comparison

Use the matching SDK to compile each fixture. An API ceiling can reject a newer method even when the JVM can resolve it. A successful installation still requires behavior tests for the operations the applet uses.

| Java Card requirement or test | jCardSim | JCardEngine | JCardRuntime |
|---|---|---|---|
| Classic 3.0.5 | Default API build | Default API build | Default target. Generated declaration comparison with six documented host additions |
| Restrict an applet to 3.0.4 | Per-card restriction unverified | Fixed 3.0.5 API | Checks references and selected factory identifiers, including SHA3-256 |
| Stable 3.1 | Dedicated target unverified | Fixed 3.0.5 API | Partial. Includes primitive views, resources, buffers, counters, XEC, EdDSA and HKDF |
| Stable 3.2 | Selected preview APIs. Stable coverage unverified | Fixed 3.0.5 API | Partial. Channel encoding, byte-array memory query, intermediate SHA-256, TLS labels and configurable RSA |
| 26.1 PQC preview | Separate `jc-preview` build exposes ML-KEM-512/768/1024 and ML-DSA-44/65/87 | No preview build identified | [Verified all six sets](Independent-Verification.md#pqc-verification) in the 3.2 full preview. DHKEM round trips on JDK 21 and 25 |
| `JCSystem.getVersion()` | Classic reports `0x0300` | Fixed `0x0300` | `0x0300` for both 3.0.x targets, `0x0301` for 3.1 and `0x0302` for 3.2 |
| Logical channels | Basic channel | Basic channel | 1–20 configurable channels with per-channel selection. Encoding query available on 3.2 |
| Extended APDUs | Checks `ExtendedLength` and processes extended commands | Extended transfers with a segmented buffer | Segmented transfers, 5 KiB echo and [controlled interruption and retry](Compatibility.md#interrupted-transfers) |
| Deselect and reset | Clears transient lists on deselect and reset. Deselect clearing is global | Context-scoped deselect clearing and card-wide reset | Also clears refused selection data. Tests cover PIN validation and transient AES key lifetime |
| Exception after `register()` | Registration is immediate. No removal found in the install exception path | Publishes during registration. No removal found in the install exception path | Removes the provisional instance, preserves existing AIDs and allows retry |
| Transaction abort | Tracks depth. Persistent writes survive abort | Tracks depth. Persistent writes survive abort | [Partial rollback](Compatibility.md#persistent-transactions) for instrumented fields, arrays and atomic Util operations. Tracks remaining commit capacity |
| Available memory | Fixed maximum values in the standard runtime | Estimates from tracked allocations | [Configurable array budgets](Compatibility.md#context-isolation-and-memory-budgets) and 3.2 byte-array reporting |
| Array views and sensitive operations | Full behavior unverified | Full behavior unverified | [Primitive views](Compatibility.md#stable-release-blockers) in instrumented code. Integrity-sensitive array creation rejected. SensitiveResult assertions raise a host diagnostic |

**Java Card evidence.** Compare the [Java Card RE 3.2 specification](https://docs.oracle.com/en/java/javacard/3.2/jc-re-spec/F74157_03.pdf) with the jCardSim [runtime](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/src/main/java/com/licel/jcardsim/base/SimulatorRuntime.java), [JCSystem proxy](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/src/main/java/com/licel/jcardsim/framework/JCSystemProxy.java) and [PQC interoperability guide](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/PQC-INTEROP.md), the JCardEngine [simulator](https://github.com/martinpaljak/JCardEngine/blob/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2/simulator/src/main/java/com/licel/jcardsim/base/Simulator.java) and [memory model](https://github.com/martinpaljak/JCardEngine/blob/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2/simulator/src/main/java/com/licel/jcardsim/base/TransientMemory.java), and the JCardRuntime [API checks](Compatibility.md#java-card-api-checks) and [lifecycle tests](../simulator/src/test/java/com/licel/jcardsim/base/InstallationLifecycleTest.java).

## GlobalPlatform compliance comparison

The **applet API package version**, **card management behavior** and **version advertised by discovery** answer different questions. For example, selecting core API 1.8 does not establish Card Specification 2.3.1 compliance.

The jCardSim column distinguishes the open-source core from **GP add-on** features advertised by Licel for its separately licensed commercial module. Add-on entries reflect vendor documentation only. Unverified add-on details should be checked with Licel before choosing a module for a specific card.

| GlobalPlatform requirement or test | jCardSim | JCardEngine | JCardRuntime |
|---|---|---|---|
| Integration | Core provides a card manager extension point. GP add-on supplies GP services | Integrated management and applet APIs | Integrated management and applet APIs |
| Applet API declarations | GP add-on. Exact package versions unverified | Core 1.8, contactless 1.4, broker 1.1 | Same default. Optional core 1.6 with contactless 1.2 and no broker, or core 1.8 with contactless 1.4 and broker 1.1 |
| Reject unsupported applet calls at install | Unverified | No selectable GP API check identified | Versioned profiles check references and reject seven known placeholder methods where declared |
| Registry and security domains | GP add-on provides registry interaction and one issuer domain. Vendor excludes supplementary domains | Issuer and supplementary domains, registry and extradition tests | Same domain and registry workflows with configurable issuer AID |
| SCP02 and SCP03 | GP add-on advertises both. SCP03 modes unverified | SCP02 and SCP03 S8/S16 via builder | Same modes via builder and `--scp`. Default SCP03 S16 |
| SCP11a | GP add-on advertises support | No SCP11a configuration | [Planned](../ROADMAP.md#scp11) after SCP02 and SCP03 regression checks |
| Lifecycle and management commands | GP add-on command coverage unverified | Selected INSTALL, DELETE, GET/SET STATUS, GET/STORE DATA and PUT KEY workflows | Same workflows with provisional instance cleanup and deferred privilege transfer |
| LOAD command | GP add-on behavior unverified | Reports unsupported. Register classes with the host first | Same host registration workflow |
| Contactless management | GP add-on coverage unverified | Contactless registry, activation and PPSE tests | Inherited tests plus stricter checks on contactless placeholders |
| CPLC and command length | GP add-on behavior unverified | CPLC data and personalization. SELECT advertises `9F65 = FF` | Configurable CPLC visibility and contents. SELECT advertises the enforced 32–255 byte Security Domain limit |
| Card Specification version | Exact coverage unverified | Selected behaviors reference 2.3.1 | Same baseline plus optional synthetic 2.3.1 Card Data for SCP03. Management profiles remain planned |

**GlobalPlatform evidence.** See Licel’s [core card manager](https://github.com/licel/jcardsim/blob/e5bafab3f5d393e2b74fd48772ccf73615868930/src/main/java/com/licel/jcardsim/base/CardManager.java) and [commercial GP module](https://jcardsim.org/jcardsim-gp), the JCardEngine [API dependencies](https://github.com/martinpaljak/JCardEngine/blob/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2/simulator/pom.xml), [Security Domain implementation](https://github.com/martinpaljak/JCardEngine/blob/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2/simulator/src/main/java/pro/javacard/engine/globalplatform/SecurityDomainApplet.java) and [GP tests](https://github.com/martinpaljak/JCardEngine/tree/7995b4f26b80f448fc81ddf6249e1a6a5f2cd8f2/simulator/src/test/java/pro/javacard/engine/globalplatform), and the JCardRuntime [profile matrix](Compatibility.md#globalplatform-profiles) and [card profile tests](../simulator/src/test/java/pro/javacard/engine/globalplatform/CardProfileTest.java).

See the [tool integration guide](Tool-Integration.md) for launch and debugging examples.

## Can I move an existing 3.0.5 applet?

Start with the unchanged applet classes and their dependencies. Use a fresh class directory compiled against the 3.0.5 API. The [launch examples](../README.md#choose-a-java-card-target) show how to check installation. Follow up with SELECT and an application command because a successful install can still lead to refused selection.

| Upstream sample, unchanged | Default SELECT | Command verified on JCardRuntime |
|---|---|---|
| jCardSim HelloWorldApplet with BaseApplet | `9000` | INS 01 returned `Hello world !` and `9000` |
| jCardSim Sha1Applet | `9000` | INS 02 echoed `010203`. INS 00 matched the host SHA-1 digest. Both returned `9000` |
| JCardEngine HelloWorldApplet | `6999` | With `--simulator-marker`, SELECT succeeded and INS 01 returned `Hello world !` and `9000` |
| JCardEngine Sha1Applet | `9000` | INS 02 echoed `010203`. INS 00 matched the host SHA-1 digest. Both returned `9000` |

These runs used the upstream source revisions above, JDK 17 and the 3.0.5 SDK API. The [probe](../scripts/UpstreamAppletProbe.java) checks response bytes and status on JCardRuntime. Both digest responses were compared with the JDK MessageDigest implementation. To repeat the checks with local checkouts after a normal build, run the following from this repository.

```sh
bash scripts/verify-upstream-applets.sh /path/to/jcardsim /path/to/JCardEngine
```

**Host integration requires migration.** JCardEngine users can generally keep `JavaCardEngine.Builder` and session calls. Update coordinates, executable paths, properties, plugin and terminal filters using the [migration checklist](../CHANGELOG.md#migration-checklist). For jCardSim, port host calls such as `CardSimulator.selectApplet` to the builder and APDU session interface, and check any proprietary modules or file-backed persistence separately. Applets that depend on simulator-specific APIs or optional Java Card features require their own tests.

For a JCardEngine applet that checks its simulator marker, keep the marker opt-in specific to that applet. With the standalone CLI and a directory containing the compiled package tree, test installation first.

```sh
java -jar jcardruntime.jar --jc-version 3.0.5 --simulator-marker --check \
  --aid 010203040506 --applet com.licel.jcardsim.samples.HelloWorldApplet classes
```

For a jCardSim host test, replace its install and select calls with the following session. Put the unchanged applet class on the test classpath. The [executable migration probe](../scripts/UpstreamAppletProbe.java) also checks the response data.

```java
var card = new pro.javacard.engine.JavaCardEngine.Builder().build();
var aid = com.licel.jcardsim.utils.AIDUtil.create("010203040506");
card.installApplet(aid, com.licel.jcardsim.samples.HelloWorldApplet.class);
try (var session = card.connect()) {
    var selected = session.transmit(com.licel.jcardsim.utils.AIDUtil.select(aid));
    if (selected.getSW() != 0x9000) throw new AssertionError("SELECT failed");
    var hello = session.transmit(new apdu4j.core.CommandAPDU(0, 1, 0, 0, 256));
    if (hello.getSW() != 0x9000) throw new AssertionError("Hello failed");
}
```

## Reproducing a comparison

Record the revision, build profile, applet compile API, JDK, provider and card settings. Use the same applet sources and APDU sequence for each applicable case. Compare status words, response bytes and state after reset. Record unsupported and unverified cases separately. Follow the [independent verification plan](Independent-Verification.md) when evaluating a compliance claim.
