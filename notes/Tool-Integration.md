# Integrating JCardRuntime with development tools

Use the same launch settings in an IDE, test runner or command-line script.
The [packaged tests](../scripts/verify-package.py) exercise these interfaces
from a separate consumer project.

## Launch a trusted applet

After [building the simulator](../README.md#build-locally), check the executable
and install the sample in a short-lived process.

```sh
java -jar tool/target/jcardruntime.jar --version
java -jar tool/target/jcardruntime.jar --jc-version 3.0.5 --gp-profile api-1.8 \
  --check --applet com.licel.jcardsim.samples.HelloWorldApplet \
  --aid 010203040506 simulator/target/runtime-test-classes
```

- Choose the executable by path and verify the product name with `--version`.
  The library and trace plugin are separate artifacts.
- Match the compile API to [the selected Java Card target](../README.md#choose-a-java-card-target).
  Choose the [GlobalPlatform API](Compatibility.md#globalplatform-profiles),
  [card profile and secure channel](Compatibility.md#card-settings) independently.
- Set `--logical-channels N` independently of the API target. Capabilities
  advertise `channels=1..20`. The start event reports the configured count,
  including the basic channel. The library equivalents are
  `withLogicalChannels(N)` and `logicalChannels()`.
- Pass `--expect-preview none|final|all` from the applet build settings.
  A mismatch with the runtime preview stops launch before installation.
  The launcher supplies the expectation explicitly. Class bytes alone do
  not identify the build profile. Keep the target, preview, class digest
  and source path together for each build. The Maven plugin records trace
  comments. Include [binary resources](Compatibility.md#stable-release-blockers)
  beside the applet classes when preparing a launch directory or JAR.
- Offer `--enable-preview none|final|all` separately from the target. Default to
  `none`. Enable the other choices only for 3.2. Map `final` to SDK 26.1
  `api_classic-preview-final.jar` and `all` to `api_classic-preview.jar`.
  Read `preview` and `pqc` from capabilities and record the active `preview`
  in the session start event. Only `all` enables the [PQC operations](Compatibility.md#preview-coverage).
  Parse the comma-separated `pqc` list for all six parameter sets. Read
  `dhkem` separately for classical curves. JDK 17 reports `none`.
  Check provider availability before launching a DHKEM applet on JDK 21+.
  Keep [SCP11](../ROADMAP.md#scp11) unavailable in the secure channel picker
  until it is advertised by the runtime.
- Pass arguments separately so paths containing spaces survive. Use `--params`
  for installation data. The `--check` process executes installation and exits.
  A later debug session installs the applet again.

## Configure APDU delivery

Keep three settings with each card configuration. Read the effective values from
`engine.cardProfile()`. The corresponding accessors are `apduBufferSize()`,
`t1InBlockSize()` and `coalesceT1Receives()`. Each engine owns its own buffer.
Create a new engine when changing these settings.

| Profile property | Default | CLI option | Valid values |
|---|---|---|---|
| `apduBufferSize` | 261 | `--apdu-buffer-size` | 261–32767 bytes |
| `t1InBlockSize` | 254 | `--t1-in-block-size` | 1–254 bytes |
| `coalesceT1Receives` | false | `--t1-receive` | Profile boolean. CLI uses `segmented` or `coalesced`. |

Explicit builder or CLI settings override individual profile properties. The
builder validates ranges at `build()`. Suggested buffer choices are 261, 512,
1024, 2048, 4096, 8192 and a custom size. Preserve the defaults for existing
projects. Keep the API target, preview selection and buffer settings independent.

### Launch a PQC sample that expects a complete command in one read

```java
var engine = new JavaCardEngine.Builder()
        .withClassLoader(loader)
        .withJavaCardVersion(JavaCardVersion.JC_3_2)
        .withPreview(Preview.ALL)
        .withApduBufferSize(4096)
        .withT1InBlockSize(254)
        .withCoalescedT1Receives(true)
        .build();
```

Install the applet and call `engine.connect("T=1")` to exercise T=1 explicitly.
The no-argument `connect()` uses `*`, which currently selects T=0.
For a CLI launch use `--jc-version 3.2 --enable-preview all --apdu-buffer-size 4096
--t1-in-block-size 254 --t1-receive coalesced` and select T=1 on the reader.

A 12-byte message plus an ML-DSA-65 signature occupies 3,321 bytes.
The extended header takes another seven bytes. With a 4,096-byte buffer,
segmented T=1 returns 254 bytes on the first read. Coalesced mode can
deliver the entire 3,321 bytes. Larger requests still require a receive loop.
`APDU.getInBlockSize()` reports the transport block size in either mode.
T=1 outgoing blocks remain 254 bytes. Short commands and T=0 keep their
existing receive behavior. Buffer size leaves API access, logical channels,
Security Domain limits and applet storage budgets unchanged.

### Detect support and test the integration

- Check `--capabilities` for `apduBufferSize=261..32767`, `t1InBlockSize=1..254`
  and `t1Receive=segmented,coalesced`. Session `start` records report the chosen
  values under those names. Embedded adapters can check for the three builder
  methods before offering controls. Keep older engines usable with their
  defaults and report a clear error if a requested option is unavailable.
- For portable applets, collect all incoming data using `setIncomingAndReceive()`,
  `getIncomingLength()`, `getOffsetCdata()` and repeated `receiveBytes()`.
  Use applet-owned scratch arrays for large keys, signatures and ciphertexts.
  Send them with `setOutgoing()`, `setOutgoingLength()` and `sendBytesLong()`.
  Test first with 261 bytes and segmented reads, then repeat with the larger
  profile. A successful large-buffer run alone can hide portability bugs.
- Debug probes must avoid storing the install buffer, APDU object or global
  APDU buffer in argument or local-variable arrays. Use primitive values or
  approved redacted copies. Test installation and processing with probes
  enabled as well as plain applet classes.

## Debug a reader session

Replace `--check` with `--vsmartcard --events`. Set `--vsmartcard-port` to
the listener port. The default idle timeout is disabled. To stop before
installation, place `-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:5005`
before `-jar`. Attach a local Java debugger, set breakpoints and resume.

Track debugger attachment, successful installation and reader power-up separately.
A listening debug socket only confirms JVM startup. Handle process exit at
each step. Test disconnect, reconnect and reset with the [debugger probe](../scripts/BreakpointProbe.java).

## Session records

Run `java -jar tool/target/jcardruntime.jar --capabilities` before launching.
Read the `jcard.capabilities.v1` line from stdout. It lists the supported
targets, GP profiles, secure channels, default target and record formats.
`revision` is the SHA-256 of the packaged CLI, or `unpackaged` for a class
directory. The version string alone can match several development builds.

With `--events`, parse lines starting with `jcard.session.v1 ` on stderr.
Split the rest on spaces, then split each field at its first equals sign.
Ignore unknown fields. Group by `session` (a fresh UUID for each launch) and
order by `seq`, starting at 1. Use a separate stderr stream for each process.

1. For a suspended JVM, attach and resume before waiting for `event=start`.
   The debugger owns the attach handshake. The start record carries the
   version, revision, Java Card target, preview, channel count, GP profile, card ID and SCP mode.
2. `install` identifies the applet by class, AID and SHA-256 of the input
   class bytes. `source` is the source filename. `installLine` and
   `processLine` are the first executable lines recorded in the class.
   Missing debug information gives `unknown` or zero. Bind breakpoints on
   class preparation because a loader can prepare multiple copies.
3. `installed` follows a successful return from installation. A successful
   `--check` exits here with a final `shutdown` record.
4. `connected` reports the reader and protocol when a card session opens.
   Read the existing `jcard.event.v1` command lines on the same stream.
   The command count restarts after reset. Session sequence numbers continue.
5. Closing a reader session, including idle expiry, emits `reset` then
   `disconnected`. A new vpcd connection can start with an APDU. It gets a
   fresh selection and reset-scoped data. Persistent applet state survives.
6. `shutdown` marks JVM shutdown. A forced kill can omit final records.
   Treat process exit as authoritative and discard stale session state.

Supply `--expect-class-sha256 HEX` to pin the exact class after any trace
plugin processing. `--source-file PATH` rejects a missing, differently named
or newer source file before installation. File times are a heuristic affected
by archive timestamps and clock skew. Use the digest to confirm the binary.
Neither check proves that the source produced the class.

The records omit APDU bodies, key material and installation parameters.
The simulator logs lengths for secure-channel data. Keep unrelated stderr,
third-party debug logs, applet traces and JVM diagnostics private.

## Interpret diagnostics

Read `--events` from stderr one complete line at a time. Recognize
`jcard.event.v1` command records and preserve unfamiliar output as diagnostics.
Treat missing exception or source details as unknown. Allocation counts use
the [simulated memory model](Compatibility.md#context-isolation-and-memory-budgets).
Check [rollback](Compatibility.md#persistent-transactions) by reading state in
a follow-up command. A transaction depth of zero can follow either commit or abort.

Enable the [comment trace plugin](COMMENT-TRACE.md) for source annotations.
The separate `--simulator-marker` option is off by default. For in-process tests,
use the [library setup](../README.md#choose-a-java-card-target) with the same
target and profiles. The default reader name is `JCardRuntime.Terminal`.

## Run jCardSim JUnit fixtures

The standard JCardRuntime JAR supports in-process fixtures using
`com.licel.jcardsim.base.Simulator` or
`com.licel.jcardsim.smartcardio.CardSimulator`. Use one simulator per fixture.
For example, given an applet class named `MyApplet` and a test command it accepts:

```java
var card = new CardSimulator();
var aid = AIDUtil.create("D0000CAFE001");
card.installApplet(aid, MyApplet.class);
ByteUtil.requireSW(card.selectAppletWithResult(aid), 0x9000);
var response = card.transmitCommand(new javax.smartcardio.CommandAPDU(0x80, 1, 0, 0));
ByteUtil.requireSW(response.getBytes(), 0x9000);
```

The five-argument `installApplet(aid, type, data, offset, length)` takes the
complete install data. The selected bytes go into the card's APDU buffer at the
same offset. The unsigned length and offset must fit both buffers. The existing
three-argument API takes only application parameters and builds the install data.
Both paths retain class isolation and normal registration checks.

Direct commands preserve selection between calls. Use `changeProtocol("T=1")`
to change the default T=0 transport. Close any explicit `connect()` session before
a direct command or reset. `reset()` power cycles the card and retains installed
applets. Construct another simulator for a fresh card. This subset covers local
applet tests. It does not emulate jCardSim remote services or terminal assignment.

### Legacy SELECT return type

JCardRuntime's `AIDUtil.select(AID)` returns an apdu4j command. Some jCardSim
tests expect a byte array. Java cannot resolve that difference from the return
type alone. For editable source, use `selectBytes(aid)` or `selectCommand(aid)`
explicitly. To compile unchanged legacy source, build the optional test JAR
from the repository root with JDK 17:

```sh
make jcardsim-compat
```

Use `tool/target/jcardruntime-jcardsim.jar` as the only simulator JAR on both
the test compiler and runner classpaths. Supply JUnit separately. The script
adds the byte-array method and marks the original method synthetic so previously
compiled apdu4j callers can still link. Rebuild this local variant after each
runtime update. The standard JAR remains unchanged.
