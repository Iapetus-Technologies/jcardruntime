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
  --aid 010203040506 simulator/target/test-classes
```

- Choose the executable by path and verify the product name with `--version`.
  The library and trace plugin are separate artifacts.
- Match the compile API to [the selected Java Card target](../README.md#choose-a-java-card-target).
  Choose the [GlobalPlatform API](Compatibility.md#globalplatform-profiles),
  [card profile and secure channel](Compatibility.md#card-settings) independently.
- Pass arguments separately so paths containing spaces survive. Use `--params`
  for installation data. The `--check` process executes installation and exits.
  A later debug session installs the applet again.

## Debug a reader session

Replace `--check` with `--vsmartcard --events`. Set `--vsmartcard-port` to
the listener port. The default idle timeout is disabled. To stop before
installation, place `-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:5005`
before `-jar`. Attach a local Java debugger, set breakpoints and resume.

Track debugger attachment, successful installation and reader power-up separately.
A listening debug socket only confirms JVM startup. Handle process exit at
each step. Test disconnect, reconnect and reset with the [debugger probe](../scripts/BreakpointProbe.java).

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
