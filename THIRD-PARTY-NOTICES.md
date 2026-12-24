# JCardRuntime third-party notices

JCardRuntime's original code is distributed under the Apache License 2.0.
The notices and terms for incorporated materials remain applicable. See
[LICENSE](LICENSE) and [NOTICE](NOTICE). The same paths are relative to
`META-INF/` in the packaged artifacts.

## What each artifact contains

- The simulator includes JCardRuntime classes and API classes derived from
  the vendor inputs below. Its ordinary Maven dependencies resolve separately.
- The standalone CLI includes the simulator and the runtime libraries below.
  It combines them into one JAR. The thin CLI and Maven plugin use Maven dependencies.
- The Maven plugin contains the comment tracing goal. Maven supplies its plugin
  API and annotations. The binary plugin JAR does not embed the simulator.
- Source archives contain project sources. The source repository also contains
  two MIT test fixtures by Martin Paljak, MemoryApplet and LegacyReport.
  See their individual headers and [MIT terms](LICENSES/MIT.txt).

## Vendor API inputs requiring distribution review

**23 December 2026 review.** The release workflow distributes the simulator
and standalone CLI with embedded vendor classes and generated indexes. Vendor
redistribution clearance remains unresolved. A Maven scope of `provided`
does not prevent this build from embedding classes.

The local simulator JAR contained the following entries when compared by path
and byte content with the resolved Maven inputs. The standalone CLI includes
the same API classes. Counts exclude generated indexes and test-only inputs.

| Input | Matching class paths | Identical bytes | Changed bytes |
|---|---:|---:|---:|
| Oracle Tools 26.0, Classic 3.0.5 | 104 | 68 | 36 |
| GlobalPlatform core 1.8 | 15 | 14 | 1 |
| GlobalPlatform contactless 1.4 | 7 | 6 | 1 |
| GlobalPlatform broker 1.1 | 6 | 6 | 0 |

**GlobalPlatform.** The resolved API and export JARs include
`META-INF/LICENSE.txt` pointing to the [GlobalPlatform agreement](https://globalplatform.org/globalplatform-license-agreement/).
Section 1 permits distribution of compliant implementations under its conditions.
It reserves rights in the specification itself. The review found no express
permission to redistribute the [API package](https://globalplatform.org/specs-library/globalplatform-card-api-org-globalplatform/)
itself or to modify and repackage its files. Confirm the original bundle terms
and obtain written clearance covering these uses, exports and generated indexes.
Core 1.6 and contactless 1.2 also supply compatibility or test inputs.

**Oracle.** The build also uses the SDK 26.1 final and full preview API JARs
to generate declaration indexes. The packaged preview implementations come
from JCardRuntime sources. Include the new indexes in redistribution review.

The [Java Card downloads page](https://www.oracle.com/java/technologies/javacard-downloads.html)
associates Tools 26.0 with the [Oracle developer license](https://www.oracle.com/a/tech/docs/otn-java-developer-license-v120418.html).
It limits use to specified internal development purposes and restricts onward
distribution. The Maven input is a third-party repack of the SDK. Confirm the
actual acquisition terms and any separate rights for API files, transformations
and indexes. The [26.1 agreement](https://www.oracle.com/a/tech/docs/oracle-java-card-development-kit-license-11112026.html)
permits certain material incorporated by unmodified tools into Java Card application
binaries. JCardRuntime executes on the host JVM and changes API classes.
That exception does not establish permission for this simulator.

The public source baseline excludes earlier GlobalPlatform API and jCardSim
archives. Preserve that boundary when importing upstream changes. Review any
vendor permission or replacement implementation against the actual packaged
contents before releasing binaries.

## Libraries in the standalone CLI

Versions are the inspected Maven inputs. The snapshot pins below distinguish
builds that Maven dependency reports label with the same SNAPSHOT version.

| Component | Version or build | License and included attribution |
|---|---|---|
| [GlobalPlatformPro](https://github.com/martinpaljak/GlobalPlatformPro) | 26.11.29-20261129.202725-1 | LGPL version 3 or later for library sources with some [MIT files](third-party/globalplatformpro-mit/LICENSE). Copyright 2009 Francois Kooman and Wojciech Mostowski, 2012–2026 Martin Paljak. See [LGPL](third-party/LGPL-3/LICENSE) and [GPL](third-party/GPL-3/LICENSE). |
| [TLV](https://github.com/martinpaljak/GlobalPlatformPro/tree/next/tlv) | 26.11.29-20261130.062341-4 | [MIT](third-party/globalplatformpro-mit/LICENSE) per the TLV source headers. The parent POM lists LGPL 3.0 with MIT exceptions. |
| [apdu4j](https://github.com/martinpaljak/apdu4j) core, prefs, pcsc-sim and remote | 26.11.29-20261129.160635-1 | [MIT](third-party/apdu4j/LICENSE) |
| [ant-javacard](https://github.com/martinpaljak/ant-javacard/tree/v26.11.25) capfile and reproducible-zip | 26.11.25 | [MIT](third-party/ant-javacard/LICENSE) |
| [Bouncy Castle](https://www.bouncycastle.org/about/license/) bcprov, bcpkix and bcutil for jdk18on | 1.87 | [Bouncy Castle license](third-party/bouncy-castle/LICENSE). The historical jCardSim notice is also retained in NOTICE. |
| [ASM](https://asm.ow2.io/) core, commons and tree | 9.10.1 | [BSD-3-Clause](third-party/asm/LICENSE) |
| [Byte Buddy](https://bytebuddy.net/) | 1.18.14 | Apache-2.0 and [embedded ASM](third-party/byte-buddy-asm/LICENSE). See NOTICE. |
| [Jackson](https://github.com/FasterXML/jackson) core and databind, annotations | 3.3.0, 2.23 | Apache-2.0. See NOTICE and the [FastDoubleParser](third-party/jackson-FastDoubleParser/LICENSE), [additional parser terms](third-party/jackson-FastDoubleParser-ThirdParty/LICENSE), [jsoniter-scala](third-party/jackson-jsoniter-scala/LICENSE) and [xjb](third-party/jackson-xjb/LICENSE) texts. |
| [SLF4J](https://www.slf4j.org/) api and simple | 2.0.20 | [MIT](third-party/slf4j/LICENSE) |
| [JLine](https://github.com/jline/jline3/tree/4.4.6) | 4.4.6 | [BSD-3-Clause](third-party/jline/LICENSE) |
| [jopt-simple](https://github.com/jopt-simple/jopt-simple/tree/jopt-simple-5.0.4) | 5.0.4 | [MIT](third-party/jopt-simple/LICENSE) |

## Before external distribution

Confirm the vendor permissions above and archive the exact dependency sources,
license evidence and build instructions. For the shaded GlobalPlatformPro
library, review [LGPL section 4](https://spdx.org/licenses/LGPL-3.0-only.html)
and the applicable GPL requirements. The workflow includes `globalplatformpro-sources.jar` from the same
timestamped Maven build and the project source archive. To rebuild with a
modified library, install the replacement in a local Maven repository, update
`gppro.version` in the root POM and run `./mvnw -B clean install` with JDK 17.
The standalone CLI is built under `tool/target/`. Verify the complete source
and relinking materials for each release. Preserve the applicable modification and reverse
engineering rights. The files in this package document attribution only.
The source and relinking review and vendor redistribution clearance remain open.
