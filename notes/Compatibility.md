# JCardRuntime compatibility guide

Choose the [Java Card target](../README.md#choose-a-java-card-target), GlobalPlatform applet API and card settings independently for each engine. Compile the applet and its dependencies against the matching vendor APIs. Run the same APDUs on each target to check behavior after installation.

## Java Card API checks

The default is 3.0.5. The installer checks symbolic references in the applet and executable helper references in the same artifact or other entries on the applet URL class path against the SDK index and the runtime index. Diagnostics distinguish a reference outside the selected target from a missing implementation. Parent-loader dependencies, reflection, custom loaders and inlined constants need separate tests. Factory checks cover selected digest, random, signature, key agreement, key pair, cipher, AEAD and key type identifiers.

[GeneratedApiTest](../simulator/src/test/java/pro/javacard/engine/GeneratedApiTest.java) compares SDK 26.0's 3.0.5 declarations with the assembled classes, including hierarchy, member visibility, values and exceptions. It normalizes the native flag for Java implementations. The comparison lists permitted host additions explicitly and checks the preview declarations against SDK 26.1. The [full inventory](API-Inventory.md) compares both SDK revisions and lists omitted symbols and metadata differences. The 3.2 byte-array memory query now declares `SystemException`. Review host additions separately from deprecation flags and the exceptions on the two APDU outgoing methods.

| Host method | Applet availability |
|---|---|
| AID.hashCode() and AID.toString() | Host overrides. The applet check follows the reference class declarations. |
| KeyBuilder.getMemoryType(Key) | 3.1 and 3.2 |
| MessageDigest.isIntermediateMessageDigestSupported(byte) | 3.2. SHA-256 intermediate output is also tested. |
| APDU.getLogicalChannelEncoding() | 3.2, basic and supplementary channel configurations |
| JCSystem.getAvailableMemory(byte[], short, byte) | 3.2, four bytes most significant first. Uses the existing simulated allocation figures. |

The [3.2 APDU API](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/APDU.html) and [JCSystem API](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/JCSystem.html) define the channel and memory queries. The [3.0.5 SensitiveArrays contract](https://docs.oracle.com/cd/E59935_01/api/javacard/framework/SensitiveArrays.html) allows a simulator to report that integrity-sensitive arrays are unavailable. The factory now rejects creation with `ILLEGAL_USE` and clearing a regular array reports `ILLEGAL_VALUE` without modifying its contents. SensitiveResult operations raise an explicit host UnsupportedOperationException. This is a development diagnostic pending actual result tracking.

### Tested boundaries

The [version tests](../simulator/src/test/java/pro/javacard/engine/JavaCardVersionTest.java) compile each applet against one SDK API. The [packaged checks](../scripts/verify-package.py) also send commands on all twelve stable target and GP profile combinations. The following case names identify evidence in the inventory. Optional algorithm support is separate from the presence of the API.

| Case | Positive fixture | Negative fixture | Result and limit |
|---|---|---|---|
| Sensitive | Query support on 3.0.5 | 3.0.4 rejects the reference | Passed. Optional integrity protection reports unavailable |
| Digest | SHA3-256 factory on 3.0.5 | Concurrent 3.0.4 engine returns `NO_SUCH_ALGORITHM` | Passed. Tests one inlined algorithm selector |
| View | Primitive views on 3.1 | 3.0.5 rejects the reference | Aliasing, bounds, access checks and rollback passed |
| PQC | 3.2 full preview | Stable targets and final preview reject symbolic and numeric selectors | [Six parameter sets](Independent-Verification.md#pqc-verification) |
| Key | Persistent AES key memory query on 3.1 | Earlier targets reject the fixture | Passed for this key type |
| Channel | Install with a helper JAR on 3.2 | 3.1 rejects the helper before installation | Passed. Channel tests also exercise 4 and 20 channels |
| Memory | Compare byte and short memory reports on 3.2 | Older targets reject the combined fixture | Passed for modeled persistent memory |
| Intermediate | SHA-256 query and intermediate digest on 3.2 | Older targets reject the combined fixture | Passed for SHA-256. Other algorithms need individual tests |

A combined fixture can fail on its first unavailable reference. It cannot establish independent rejection of every method it uses. Rows marked Open in the inventory still need individual tests and a review of whether the behavior is mandatory or optional for the target.

## Installation and ownership

The [lifecycle tests](../simulator/src/test/java/com/licel/jcardsim/base/InstallationLifecycleTest.java) exercise two applets using [Java Card RE 3.2 sections 4.6, 7.6.2 and 11.2](https://docs.oracle.com/en/java/javacard/3.2/jc-re-spec/F74157_03.pdf) as the reference.

- `register()` makes the instance visible during installation. Successful return completes the installation, transfers single-holder privileges and advances the GlobalPlatform update counter. Missing registration, an uncaught exception or an open transaction fails installation. A retry can reuse the AID. A duplicate attempt preserves the existing instance.
- The host API reports an exception or unfinished transaction in `uninstall()` through `JavaCardEngineException` after removing the instance. Check the registry before retrying deletion.
- Refused selection clears the candidate context’s deselect buffers. Leaving the last active channel in the context clears deselect-scoped arrays and transient AES keys. Reset-scoped arrays and OwnerPIN validation survive that switch until reset unless applet code clears them. In the Java API, `connect("T=1", true)` requests reset when that session closes.
- Cleanup covers instance registration and aborts open transactions. Loaded package state and changes outside a transaction can outlive an unsuccessful installation.

## Stable release blockers

The 3.1 and 3.2 profiles are partial. The [stable release checks](API-Inventory.md#stable-release-checks) compare each target with its predecessor. Across the complete SDK 26.0 profiles, 81 declarations are missing on 3.1 and 96 on 3.2. These totals include inherited gaps, optional packages and types such as package-private SerialComm. Missing, gated, changed and unverified entries block a claim of full compatibility until each has passing evidence or a documented reason for exclusion. Even an exact declaration match needs a behavior test. A passing test applies only to the cases shown.

### Runtime and services

Use the [Java Card runtime specification](https://docs.oracle.com/en/java/javacard/3.2/jc-re-spec/F74157_03.pdf) and the [Classic API](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/) when extending the [version fixtures](../simulator/src/test/java/pro/javacard/engine/JavaCardVersionTest.java). The services below start at 3.1 unless indicated.

| Area | Tested behavior | Unsupported or unverified behavior |
|---|---|---|
| Logical channels | Independent card setting on all targets. One channel by default, with MANAGE CHANNEL returning `6881`. Four and twenty channel fixtures exercise automatic and explicit opening, both CLA encodings, two applets, selection, close, repeat access and reset. The encoding query requires 3.2. | Verify malformed commands, automatic supplementary default selection, multiple interfaces and mixed selectable types. GP secure session state remains card-wide. |
| Applet lifetime | Per-channel selection, assigned and CLA channels, active instances, MultiSelectable callbacks and CLEAR_ON_DESELECT cleanup after the last active channel in the context. | Other package layouts and combinations of callbacks need more tests. |
| Primitive views | Byte, boolean, short and JCint views share storage with instrumented indexing. Tests cover access modes, attributes, nested byte slices, overlapping Util copies, transaction rollback and [context access](../simulator/src/test/java/com/licel/jcardsim/base/ContextMemoryTest.java). | Object views and sensitive arrays are unavailable. Full lifetime, memory and cross-context coverage remains open. Uninstrumented helpers and some provider APIs can see a placeholder. Copy into ordinary arrays before crossing those boundaries. |
| ByteBuffer | Wrapped and direct buffers, shared slices, position and limit changes, byte order, read-only and bounds checks, rollback for wrapped data. | Direct storage is outside transaction and memory accounting. Temporary and global references cannot be wrapped. |
| Resources | Read-only views of a whole resource or range, missing files, invalid offsets, packaged JAR lookup and isolation from unrelated JARs. | The cache measures payload bytes only. Heap overhead and card memory budgets exclude this storage. |
| Event and serial interfaces | Installation rejects the unimplemented EventRegistry fixture. | Event registration, dispatch and serial hardware are unavailable. |
| [MonotonicCounter](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/security/util/MonotonicCounter.html) | Big-endian widths 1–8, increasing values, unchanged value on overflow and increments surviving abort. Persistent state survives deselection and reset within one engine. | No persistence across engine or process restarts. |
| [TimeDuration](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/framework/time/TimeDuration.html) and SysTime | Signed microsecond arithmetic, conversion, overflow and deterministic uptime. Supply a monotonic nanosecond source with `withNanoClock(LongSupplier)`. The default uses `System.nanoTime()`. | Uptime restarts on simulated power-down. Clock accuracy on physical cards is unverified. |
| [CertificateParser](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/security/cert/CertificateParser.html) | DER X.509 parse and build callbacks, read-only field data, filtering, serial and extension ranges and truncated input. | Key callbacks, public key extraction, authentication and verification are unavailable. Additional field ordering and malformed input cases need verification. |

For `Resources.getResources()`, place `fixture/javacard-resources/7.bin` beside the package containing `fixture/Probe.class` in the same JAR or class directory. Use the unsigned decimal resource ID as the filename stem. The simulator caches up to 32,767 bytes per class and ID on first use. `Simulator.resourceBytes()` reports cached payload size. Missing resources and invalid ranges raise IOException.

### Cryptographic variants

These tests use Bouncy Castle 1.87. Round trips check integration. The [reference comparison](Independent-Verification.md#reference-run) covers the view and counter transaction separately.

| First target and service | Tested behavior | Unsupported or unverified behavior |
|---|---|---|
| 3.1 keys and XEC | Byte-aligned generic secrets, X25519 and X448 agreement, deterministic X25519 generation using an HMAC counter-mode spec. | Other seeded generation, imported key validation, parameter-only DH, DSA and EC keys, custom primality settings and key changes after initialization lack coverage or implementation. |
| 3.1 EdDSA | Ed25519 and Ed448 round trips including prehash with the four-argument factory and null digest and padding selectors. The explicit 3.2 Ed25519 selector is rejected on 3.1. | Nonempty Ed25519 contexts are unsupported. Explicit 3.2 Ed448 and prehash selectors need independent tests. |
| 3.1 [derivation](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/security/derivation/DerivationFunction.html) | HKDF SHA-256, OneShot and split 42-byte output against RFC 5869 A.1. Counter mode is limited to HMAC. | SHA-1, SHA-384, SHA-512 and generic or AES destination keys need further checks. Feedback, double pipeline, IEEE, ICAO, X9.63 and TLS 1.1/1.2 PRFs are unavailable. |
| 3.2 label expansion | TLS 1.3 HKDF-Expand-Label with SHA-256 against an OpenSSL vector. | DTLS and other hashes remain unverified. |
| 3.2 digest and random | Non-destructive intermediate SHA-256, OneShot rejection for ordinary and initialized digests, and the external-access RandomData factory. | Other digest variants and random use across contexts remain unverified. |
| 3.2 [PSS](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/security/Signature.html) and [OAEP](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/crypto/Cipher.html) | SHA-256 with MGF1 SHA-1, PSS salt length 16, default parameter mismatch and OAEP round trip with a disposable test key. | Extended precomputed PSS is unsupported. Other combinations need individual vectors. |
| Optional algorithms | The inventory tracks names and numeric constants separately from execution. | SM2, SM3, SM4, FRP256v1, parameterized SM2 agreement, AES CFB, XTS, the 3.1 CTR selector, 512-bit AES, alternate ISO9796 trailers and biometric clearing remain unavailable. |

## Preview coverage

Choose Java Card 3.2 with `--enable-preview all` or `Preview.ALL` for the [SDK 26.1 full preview](Independent-Verification.md#pqc-verification). The stable targets and final preview reject PQC. The final and full preview indexes admit the BDH interface and ECSDSA constants. BDH and both ECSDSA variants return `NO_SUCH_ALGORITHM` in both previews. The [version fixtures](../simulator/src/test/java/pro/javacard/engine/JavaCardVersionTest.java) exercise the profile boundaries and the operations below.

| Parameter set | Public bytes | Expanded private bytes | Seed bytes | Ciphertext or signature bytes |
|---|---:|---:|---:|---:|
| ML-KEM-512 | 800 | 1632 | 64 | 768 |
| ML-KEM-768 | 1184 | 2400 | 64 | 1088 |
| ML-KEM-1024 | 1568 | 3168 | 64 | 1568 |
| ML-DSA-44 | 1312 | 2560 | 32 | 2420 |
| ML-DSA-65 | 1952 | 4032 | 32 | 3309 |
| ML-DSA-87 | 2592 | 4896 | 32 | 4627 |

- **Keys.** Build matching public and private keys with [PQCKeyFactory](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/security/pqc/PQCKeyFactory.html). Use `ATTR_SEED` only with private keys. Generate using the factory or `new KeyPair(pub, priv).genKeyPair()`. The seed overload derives the public key, expanded key or both. [EncodableKey](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/security/pqc/EncodableKey.html) export and ML-KEM public extraction return the end offset. Imports enforce length. Validation of arbitrary encodings remains provider-dependent.
- **Lifetime.** Persistent storage journals key bytes and initialized state together. Abort tests cover clearing, importing and regenerating keys. An interrupted command restores a cleared key. Transient reset and deselect storage clear with the corresponding event. The JVM simulator cannot reproduce a physical tear halfway through a provider call.
- **[ML-KEM](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacardx/crypto/kem/KEM.html).** Request encapsulation, decapsulation or both. Add `MODE_EXPAND` to a decapsulation-capable mode to accept seeds. Senders accept encoded or object public keys. The 32-byte shared secret can go to an array or a matching range in a generic or AES key. A modified full-size ciphertext preserves provider implicit rejection. A short buffer fails bounds checking.
- **[ML-DSA](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/security/Signature.html).** Use null digest and padding selectors and disable external access. The four cipher selectors combine ordinary messages or 64-byte external μ with expanded-only or seed-capable signing. Ordinary signatures support 0–255 context bytes and multipart input. External μ rejects multipart updates and context initialization. OneShot takes a complete input. All four selectors reject general precomputed hash operations. [NIST verification vectors](Independent-Verification.md#independent-preview-vectors) cover context and external μ on all three parameter sets.
- **Erasure.** The simulator clears owned temporary seed, expanded private and shared-secret arrays and destroys provider private parameters after use. Each operation reads the current key. No expanded private key cache survives replacement or clearing. Multipart data is buffered in host memory and discarded after completion, reinitialization or first use after reset. The JVM, transaction log and providers can retain copies until garbage collection. Use disposable development credentials.

### Classical DHKEM

The full preview uses the public Java KEM API with a DHKEM provider on JDK 21+. The following local round trips passed on JDK 21 and 25 for both object and encoded public keys. JDK 17 reports `NO_SUCH_ALGORITHM` on every curve. The [independent comparison](Independent-Verification.md#independent-preview-vectors) passed in both directions on all five curves with JDK 25 and PyHPKE 0.6.3.

| Curve | Applet key type | Encapsulation bytes | Shared secret bytes |
|---|---|---:|---:|
| P-256 | EC FP | 65 | 32 |
| P-384 | EC FP | 97 | 48 |
| P-521 | EC FP | 133 | 64 |
| X25519 | XEC | 32 | 32 |
| X448 | XEC | 56 | 64 |

## Runtime behavior

- [JavaCardVersionTest](../simulator/src/test/java/pro/javacard/engine/JavaCardVersionTest.java) exercises per-card isolation and applet compatibility. It includes 3.1 byte views and the 26.1 preview boundary.
- The [APDU buffer](Tool-Integration.md#configure-apdu-delivery) defaults to 261 bytes. Receive large commands in segments. Incoming lengths must fit a signed short. Exercise response bounds and short and extended expected lengths separately.
- [CallbackTransactionTest](../simulator/src/test/java/com/licel/jcardsim/base/CallbackTransactionTest.java) covers transaction depth at callback boundaries. Normal return from `process()` with a pending transaction discards the response and yields `6F00`. Explicit ISO status words survive cleanup.
- Use trusted applet classes. The simulator provides development diagnostics for selected firewall rules.

## Interrupted transfers

Use [TransferRecoveryTest](../simulator/src/test/java/com/licel/jcardsim/base/TransferRecoveryTest.java)
or the [standalone example](../scripts/InterruptionProbe.java). Cast the
session returned by `card.connect("T=1", true)` to `SimulatorSession` and call
`session.transceive(command.getBytes(), SimulatorSession.Interruption.T1_ABORT_SEND, 1)`.
The last argument skips one complete data block before interrupting the next.
Zero targets the first block. A fault applies to one command and expires if
the command never reaches the selected transfer point.

| Interruption | Trigger | Applet exception reason |
|---|---|---|
| `T0_NO_GET_RESPONSE` | Declare a nonempty response to a command carrying input data | `NO_T0_GETRESPONSE` |
| `T0_NO_REISSUE` | Declare a response longer than the nonzero Le of a command without input data | `NO_T0_REISSUE` |
| `T1_ABORT_RECEIVE` | Receive the targeted incoming data segment | `T1_IFD_ABORT` |
| `T1_ABORT_SEND` | Send the targeted outgoing block | `T1_IFD_ABORT` |

Use zero for T=0. The applet sees the corresponding APDU error state.
Further transfer attempts fail. The host gets a `BIBOException` with an
`APDUException` cause even if the applet caught the original exception.
No response or status is delivered. Pending transactions abort and the
session can immediately accept a new command.

The applet handles ISO command chaining via the original CLA bit. Repeated
receives move data into the APDU buffer. Extended T=1 reads default to one 254-byte block. Incoming block size and
coalescing are configurable per card. Coalesced reads still observe modeled
block interruptions. T=1 output uses 254-byte blocks. Short reads may aggregate the full input.
`setOutgoingNoChaining` limits output to 252 bytes on T=1 and 256 on T=0.
The ordinary host interface exchanges whole commands. It does not implement
a wire protocol, timing, automatic ISO command reassembly, or every T=0 Le
conversion. The applet can check Le and return `6Cxx` itself.

## Context isolation and memory budgets

[ContextMemoryTest](../simulator/src/test/java/com/licel/jcardsim/base/ContextMemoryTest.java) exercises two applets in separate simulated packages. A shareable call switches to the server context. An instrumented caller can receive an array reference but attempting to read, write, query the length or copy a tracked private array from another context raises `SecurityException`. Global arrays remain accessible. Deselect-scoped data also requires its owner context to be selected. A cached shareable proxy rejects calls after the server is removed.

Instrumented field and reference-array stores reject APDU objects and global
array references, including the APDU buffer. Local variables may hold them.
Shareable calls across packages reject direct private isolated objects and
selected provider objects (keys, key pairs, ciphers, signatures, digests and
random generators) in arguments and results. Nested object graphs and every
provider method are outside this check. SensitiveResult remains unavailable
inside a shareable callback and after reset. No result lifetime is emulated.

Set optional byte budgets in a [card profile](#card-settings). For example, add these lines to a copy of [development.properties](../profiles/development.properties).

```properties
persistentBytes=32768
resetBytes=2048
deselectBytes=512
```

- Budgets apply to modeled array storage after the engine boots. Each pool is independent. Omitted values keep the existing integer maximum. A byte or boolean counts as one byte, a short or reference two and an int four. Event totals include boot allocations. `JCSystem.getAvailableMemory` reports the remaining modeled budget within the API's return range.
- An oversized persistent allocation raises `OutOfMemoryError`. A transient request over budget raises `SystemException.NO_TRANSIENT_SPACE`. Reset and deselection clear contents while keeping allocated space reserved.
- Failed installation and deletion release the instance's tracked arrays except those found through loaded package statics or surviving isolated applet fields. The scan follows ordinary isolated objects and reference arrays. Retained package allocations stay charged while reachable. Later removals revisit them. `JCSystem.requestObjectDeletion()` schedules a scan after command cleanup. Unreachable tracked applet arrays are cleared and their budget is returned. The scan cannot see references hidden in arbitrary host objects. Use isolated applets for this feature.
- Checks cover instrumented single-dimensional primitive and reference arrays supported by the simulator and selected framework methods. Exposed applets, uninstrumented dependencies, object headers, native code, reflection and provider-managed storage can bypass the model. SensitiveResult assertions continue to report unavailable before and after reset. Use a reference card to validate hardware-specific resource and firewall behavior.

## Persistent transactions

The [transaction tests](../simulator/src/test/java/com/licel/jcardsim/base/PersistentTransactionTest.java) check the contents of persistent objects after commit, explicit abort, an uncaught ISO exception, an unfinished command and reset. See [Java Card RE chapter 7](https://docs.oracle.com/en/java/javacard/3.2/jc-re-spec/F74157_03.pdf#page=69) and the [Util API](https://docs.oracle.com/en/java/javacard/3.2/jcapi/api_classic/javacard/framework/Util.html).

- During an explicit transaction, the simulator records the original value on the first write to each supported location. Commit keeps the new values. Abort and reset restore originals. Command observers see transaction depth after cleanup. Read the data back in a second command to verify the outcome.
- Instrumented applet classes cover mutable instance and static fields, and byte, boolean, short, int and reference array stores. Atomic `Util.arrayCopy`, `arrayFill` and `setShort` reserve their entire destination range before writing. Transient arrays, `arrayCopyNonAtomic` and `arrayFillNonAtomic` bypass the log. When atomic and non-atomic writes overlap, abort restores any location already logged. Use separate ranges for portable tests.
- The modeled commit buffer holds 32,767 bytes per engine. Each distinct byte or boolean costs one byte, a short or reference two and an int four. Repeated writes reuse the entry. `getUnusedCommitCapacity()` reports the balance. An operation that would overflow raises `TransactionException.BUFFER_FULL` before any partial atomic copy or fill. Actual card overhead varies.
- Direct stores in exposed applets, external uninstrumented classes, reflection, native bulk operations and provider internals bypass bytecode instrumentation. Persistent applet arrays allocated inside a transaction are charged to memory but their initial contents need no undo entries. Abort clears them, releases their modeled storage and restores logged references. JVM locals can still hold aliases. Ordinary object headers, transient allocation rollback, provider internals, power loss mid-instruction and card-specific commit metadata remain outside this model.

### Transaction comparison

Install [TransactionVector](../simulator/src/test/java/com/licel/jcardsim/base/TransactionVector.java)
on a fresh simulator, select it and send `8001000008`. The eight response
bytes report the new array's first byte (zero for a null reference), four
destination bytes, the two-byte commit capacity used and final depth.
The vector performs overlapping atomic copy and non-atomic fill before abort.

| Local run on 24 December 2026 | Data and status | Observation |
|---|---|---|
| JCardRuntime | `00000000090005009000` | Restored the field and three logged bytes. The fourth byte retained the non-atomic fill. The logged reference and three bytes cost five bytes. |
| jCardSim 3.0.5 | `07111109090000009000` | The reference and writes survived. Reported capacity usage was zero. |

The comparison binary had SHA-256 `93a3ab54117bd4a800780fdef7bc31dc333dff4f48af1a9e45019e0456d646db`.
These results distinguish two development simulators. Physical-card behavior,
especially for overlapping non-atomic writes, remains unverified.

## GlobalPlatform profiles

| `--gp-profile` | Core | Contactless | Broker | Installation |
|---|---|---|---|---|
| `current` (default) | 1.8 | 1.4 | 1.1 | Permissive |
| `api-1.6` | 1.6 | 1.2 | Absent | Checks references and implementation |
| `api-1.8` | 1.8 | 1.4 | 1.1 | Checks references and implementation |

These versions describe package declarations. [GlobalPlatformProfileTest](../simulator/src/test/java/pro/javacard/engine/GlobalPlatformProfileTest.java) checks the installation boundary. The versioned profiles reject references to seven placeholders where declared.

- `GPSystem` has placeholders for `getCardInfo` and `getCardInfoLength`.
- `GPCLSystem` has placeholders for `isCommunicationInterfaceEnabled`, `getSecureElementType`, `getHostDeviceUserInterfaceState`, `launchHostDeviceApplication` and `checkCommunicationInterfaceAccess`.

`setATRHistBytes` returns false. Contactless calls to `setVolatilePriority`, `getCardCLInfo` and `setCommunicationInterface` report unsupported functionality. Verify broker behavior per operation.

## Card settings

The management implementation combines SCP02 and SCP03 with selected GlobalPlatform commands. Optional discovery follows [Card Specification 2.3.1 Appendix H](https://globalplatform.org/wp-content/uploads/2018/05/GPC_CardSpecification_v2.3.1_PublicRelease_CC.pdf#page=327). Treat the advertised version as synthetic discovery data. Use [reference traces](Independent-Verification.md) to establish behavior for a specific card and firmware.

Load [development.properties](../profiles/development.properties) with `--card-profile` or pass a `CardProfile` instance to `JavaCardEngine.Builder.withCardProfile`. An engine's `cardProfile()` returns the initial settings. Read the live card via APDUs after personalization. No settings are written back to the file.

| Property | Meaning and default |
| --- | --- |
| `persistentBytes` | Optional nonnegative budget for persistent array storage after boot. |
| `resetBytes` | Optional nonnegative budget for reset-scoped arrays after boot. |
| `deselectBytes` | Optional nonnegative budget for deselect-scoped arrays after boot. |
| `id` | Required file identifier of 1–64 letters, digits, periods, underscores or hyphens. The built-in profile is `current`. |
| `issuerAid` | Initial issuer security domain AID, 5–16 bytes of hex. Defaults to `A000000151000000`. Built-in package and module collisions are rejected. |
| `cplc` | Raw 42-byte hex value without the 9F7F tag or length. Defaults to the existing simulator data. Use synthetic values. |
| `atr` | Optional hex override for the engine, synthesized terminal and local CLI adapters. An explicit adapter ATR takes priority. Basic checks cover initial byte and length only. Configure a matching reader protocol separately. |
| `exposeCplc` | Defaults to true. False returns `6A88` for GET DATA 9F7F. The issuer retains its internal CPLC and authorized personalization behavior. |
| `maxCommandData` | 32–255 bytes, default 255. SELECT advertises the value in 9F65. A Security Domain command over the limit returns `6700` before dispatch. This applies to each transmitted command, including wrapping overhead. |
| `advertiseGp231` | Defaults to false. True generates Card Data at the issuer and rejects attempts to replace generated tags 66 and 73 via STORE DATA. SCP03 S8 reports option 70 and S16 reports 71 in hexadecimal. SCP02 remains usable with discovery off. |

CLI secure channel options are `--scp scp03-s16` (default), `--scp scp03-s8` and `--scp scp02`. The CLI uses existing development keys. The file format intentionally excludes keys. Java callers can continue using `withSCP`.

[CardProfileTest](../simulator/src/test/java/pro/javacard/engine/globalplatform/CardProfileTest.java) checks SELECT and Card Data bytes, SCP03 options, CPLC visibility, invalid settings, authenticated issuer renaming and command limits using GlobalPlatformPro.
