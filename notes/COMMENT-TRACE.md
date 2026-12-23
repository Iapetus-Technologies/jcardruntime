# JCardRuntime comment tracing

_Modified by JCardRuntime contributors in 2026._

Log the comments of your applet source as the engine runs the code below them.
The applet artifact stays a plain Java Card class set. The plugin records metadata and the engine inserts logging calls at load time.

## Quickstart

Write comments inside method bodies, in whatever form your project uses to mark a meaningful line:

```java
// step: Dispatch on INS
switch (buffer[ISO7816.OFFSET_INS]) {
```

Add the plugin to the applet module (the one that runs `javac`):

```xml
<plugin>
    <groupId>local.jcardruntime</groupId>
    <artifactId>jcardruntime-maven-plugin</artifactId>
    <version>0.1.0-SNAPSHOT</version>
    <executions>
        <execution>
            <goals>
                <goal>trace</goal>
            </goals>
        </execution>
    </executions>
</plugin>
```

The build records every `//` line inside a method body, without a convention of its own. One regex, searched in each recorded line, brings in yours: `step:` for the form above, `REQ_\d+` for `// REQ_123: ...` tags, `.` for every comment. Unset means silent:

* Tests: `Preferences.of(JavaCardEngine.TRACE_FILTER, "step:")` on the `Builder`, or `-Djcardruntime.trace.filter=step:`
* jcardruntime.jar: `java -Djcardruntime.trace.filter=step: -jar tool/target/jcardruntime.jar --vsmartcard applet.jar`

```
[INFO] trace - MemoryApplet.java:91 // step: Dispatch on INS
```

## What gets logged, and when

A comment logs when the first line of code below it runs, and it logs every time that line runs. The comment text below says what each one does.

```java
import javacard.framework.ISOException;

// above the class, never logged
public class Flow {
    // above a field, never logged
    static int total;
    static final boolean DEBUG = false;

    static {
        // static initializer, logged once when the class initializes
        total = 0;
    }

    // above a constructor, never logged
    public Flow(int n) {
        // first line of a constructor, logged before super() runs
        super();
        // after super(), logged once per construction
        total = n;
    }

    // above a method, never logged
    public static void run(int n, byte ins) {
        // start of method, logged once per call
        total = 0;
        if (DEBUG) {
            // inside code javac removed: dropped at build time and reported, never logged
            total = -1;
        }
        // above while, logged once when control reaches the loop
        while (n > 0) {
            // inside while, logged per iteration
            n--;
        }
        // above for, logged once
        for (int i = 0; i < 2; i++) {
            // inside for, logged per iteration
            total += i;
        }
        // above if, logged once per pass, whichever branch runs
        if (total > 100) {
            // then branch, logged only when taken
            total = 100;
        } else {
            // else branch, logged only when taken
            total = -total;
            // no code below it in this block: dropped at build time and reported, never logged
        }
        // above try, logged once per pass
        try {
            // inside try, logged once per pass
            if (ins == 2) {
                // about to throw, logged only when thrown
                ISOException.throwIt((short) 0x6A80);
            }
        } catch (ISOException e) {
            // inside catch, logged only when thrown
            total = e.getReason();
        } finally {
            // inside finally, logged on the normal path only: javac copies the finally body per exit path
            total++;
        }
        // above switch, logged once per pass
        switch (ins) {
            case 1:
                // case 1, logged only when this case runs
                total += 10;
                break;
            default:
                // default, logged only when no case matched
                total += 20;
        }
        // end of a void method, logged when it returns
    }
}
```

A comment attaches to the next executable line in its block. The plugin reports the file and line for comments with no matching code, including branches removed by javac. A closing brace can hold the implicit return of a void method or constructor. A comment before a do-while condition runs on each iteration.

The engine logs before executing the instruction, including a call that throws. For `finally`, javac can emit multiple copies and the engine instruments the first. Put separate comments in the catch block and after the try statement to distinguish exit paths.

## How tracing works

1. At `prepare-package`, the `trace` goal parses source blocks and line tables and adds a `CommentTrace` attribute to each class in `target/classes`. Repeating the goal replaces the metadata. Use matching plugin and simulator versions.
2. When a filter is configured, `CommentTraceInterceptor` reads the attribute as the applet loads and inserts a call before each matching code line. It positions loop-entry calls so backward jumps skip them. A missing attribute produces a warning.
3. At runtime, `Simulator.trace` logs matching comments at INFO through `pro.javacard.engine.trace`.

## Attribute format

Each source file has one map shared by its compiled classes. Each class executes the entries for its own lines. The attribute starts with a `u2` count. Each entry contains a `u2` line number, a `u1` flag for a loop-entry comment and a `u2` constant pool index for the UTF-8 text `File.java:NN // text`. An empty map marks a processed class with no qualifying comments.
