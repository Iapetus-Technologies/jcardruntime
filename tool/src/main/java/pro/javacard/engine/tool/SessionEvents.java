// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.tool;

import apdu4j.core.BIBO;
import com.licel.jcardsim.base.InstallSpec;
import com.licel.jcardsim.base.SimulatorSession;
import org.objectweb.asm.*;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

final class SessionEvents {
    private final boolean enabled;
    private final UUID id = UUID.randomUUID();
    private int sequence;
    private boolean stopped;

    SessionEvents(boolean enabled) {
        this.enabled = enabled;
    }

    private static String digest(InputStream in) throws Exception {
        try (in) {
            var hash = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[8192];
            for (int n; (n = in.read(buffer)) != -1;) {
                hash.update(buffer, 0, n);
            }
            return HexFormat.of().formatHex(hash.digest());
        }
    }

    static String runtime(String version) throws Exception {
        var file = Path.of(JCardTool.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        return "version=" + version + " revision=" + (Files.isRegularFile(file) ? digest(Files.newInputStream(file)) : "unpackaged");
    }

    synchronized void emit(String event, String fields) {
        if (enabled && !stopped) {
            System.err.printf("jcard.session.v1 session=%s seq=%d event=%s%s%n", id, ++sequence, event,
                    fields.isEmpty() ? "" : " " + fields);
        }
    }

    synchronized void stop() {
        emit("shutdown", "");
        stopped = true;
    }

    void inspect(InstallSpec spec, String expected, String sourceFile) throws Exception {
        if (!enabled && expected == null && sourceFile == null) {
            return;
        }
        var type = spec.getAppletClass();
        var url = type.getResource("/" + type.getName().replace('.', '/') + ".class");
        if (url == null) {
            throw new IllegalArgumentException("Applet bytecode unavailable");
        }
        var connection = url.openConnection();
        byte[] bytes;
        try (var in = connection.getInputStream()) {
            bytes = in.readAllBytes();
        }
        var hash = digest(new java.io.ByteArrayInputStream(bytes));
        var info = new Locations();
        new ClassReader(bytes).accept(info, ClassReader.SKIP_FRAMES);
        if (expected != null && !expected.equalsIgnoreCase(hash)) {
            throw new IllegalArgumentException("Stale applet class, SHA-256 mismatch");
        }
        if (sourceFile != null) {
            var source = Path.of(sourceFile);
            Path filename = source.getFileName();
            if (filename == null || !filename.toString().equals(info.source) || !Files.isRegularFile(source)
                    || Files.getLastModifiedTime(source).toMillis() > connection.getLastModified()) {
                throw new IllegalArgumentException("Stale or mismatched applet source, rebuild with debug information");
            }
        }
        emit("install", "class=" + type.getName() + " aid=" + spec.getAID() + " sha256=" + hash
                + " source=" + info.source + " installLine=" + info.install + " processLine=" + info.process);
    }

    private static final class Locations extends ClassVisitor {
        String source = "unknown";
        int install;
        int process;

        Locations() {
            super(Opcodes.ASM9);
        }

        @Override
        public void visitSource(String file, String debug) {
            if (file != null && file.matches("[\\w.$-]+")) {
                source = file;
            }
        }

        @Override
        public MethodVisitor visitMethod(int access, String name, String descriptor, String signature, String[] exceptions) {
            return new MethodVisitor(Opcodes.ASM9) {
                @Override
                public void visitLineNumber(int line, Label start) {
                    if (install == 0 && name.equals("install") && descriptor.equals("([BSB)V")) {
                        install = line;
                    }
                    if (process == 0 && name.equals("process") && descriptor.equals("(Ljavacard/framework/APDU;)V")) {
                        process = line;
                    }
                }
            };
        }
    }

    BIBO reader(BIBO delegate, String reader, String protocol) {
        if (!enabled) {
            return delegate;
        }
        String fields = "reader=" + reader + " protocol=" + protocol.replace(" ", "");
        emit("connected", fields);
        ((SimulatorSession) delegate).onClose(() -> {
            emit("reset", fields);
            emit("disconnected", fields);
        });
        return delegate;
    }
}
