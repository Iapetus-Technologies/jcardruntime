// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine;

import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.*;
import javacard.security.CryptoException;
import org.testng.annotations.Test;

import javax.tools.ToolProvider;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Random;

import static org.testng.Assert.*;
import static pro.javacard.engine.JavaCardVersion.*;

public class JavaCardVersionTest {
    private static final AID AID = AIDUtil.create("01020304050607");

    // Compile with exactly one vendor API, never the simulator or the test class path.
    private static URLClassLoader compile(JavaCardVersion version, String body) throws Exception {
        Path dir = Files.createTempDirectory(Path.of("target"), "jc-fixture-");
        Path java = dir.resolve("Probe.java");
        Files.writeString(java, """
                package fixture;
                import javacard.framework.*;
                import javacard.security.*;
                import javacardx.apdu.ExtendedLength;
                public class Probe extends Applet implements ExtendedLength {
                    public static boolean jcardruntime;
                    private byte[] data = new byte[5200];
                    private byte[] counter = JCSystem.makeTransientByteArray((short)1, JCSystem.CLEAR_ON_RESET);
                    public static void install(byte[] b, short off, byte len) { new Probe().register(); }
                    public void process(APDU apdu) {
                        if (selectingApplet()) return;
                        byte[] buf = apdu.getBuffer();
                        %s
                    }
                }
                """.formatted(body) + (body.contains("Helper.read") ? """
                class Helper {
                    static byte read(APDU apdu) { return apdu.getLogicalChannelEncoding(); }
                }
                """ : ""));
        Path api = Path.of("target/sdk/lib/api_classic-" + version.sdkVersion() + ".jar");
        assertEquals(ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-proc:none", "-classpath", api.toString(), "-d", dir.toString(), java.toString()), 0);
        return new URLClassLoader(new URL[]{dir.toUri().toURL()}, JavaCardVersionTest.class.getClassLoader());
    }

    private static JavaCardEngine card(JavaCardVersion target, ClassLoader loader) {
        return new JavaCardEngine.Builder().withClassLoader(loader).withJavaCardVersion(target).build();
    }

    private static Class<? extends Applet> probe(ClassLoader loader) throws Exception {
        return loader.loadClass("fixture.Probe").asSubclass(Applet.class);
    }

    @Test
    public void versionAndApiBoundaries() throws Exception {
        assertEquals(JavaCardEngine.create().javaCardVersion(), JC_3_0_5);
        expectThrows(IllegalArgumentException.class, () -> JavaCardVersion.parse("3.2-preview"));
        for (var version : values()) {
            assertEquals(JavaCardVersion.parse(version.toString()), version);
            assertEquals(JavaCardVersion.parse(version.sdkVersion()), version);
            String feature = switch (version) {
                case JC_3_0_4 -> "buf[2] = (byte)new UserException().getReason();";
                case JC_3_0_5 -> "buf[2] = (byte)(SensitiveArrays.isIntegritySensitiveArraysSupported() ? 1 : 0);";
                case JC_3_1 -> """
                        Key key = KeyBuilder.buildKey(KeyBuilder.TYPE_AES, KeyBuilder.LENGTH_AES_128, false);
                        buf[2] = (byte)(KeyBuilder.getMemoryType(key) == JCSystem.MEMORY_TYPE_PERSISTENT ? 0 : 1);
                        """;
                case JC_3_2 -> """
                        short[] words = new short[2];
                        JCSystem.getAvailableMemory(words, (short)0, JCSystem.MEMORY_TYPE_PERSISTENT);
                        JCSystem.getAvailableMemory(buf, (short)3, JCSystem.MEMORY_TYPE_PERSISTENT);
                        buf[2] = (byte)(apdu.getLogicalChannelEncoding() == APDU.LC_ENCODING_NO
                            && MessageDigest.isIntermediateMessageDigestSupported(MessageDigest.ALG_SHA_256)
                            && Util.getShort(buf, (short)3) == words[0] && Util.getShort(buf, (short)5) == words[1] ? 0 : 1);
                        """;
            };
            try (var loader = compile(version, feature + """
                    Util.setShort(buf, (short)0, JCSystem.getVersion());
                    apdu.setOutgoingAndSend((short)0, (short)3);
                    """)) {
                var applet = probe(loader);
                for (var target : values()) {
                    var engine = card(target, loader);
                    if (target.compareTo(version) < 0) {
                        var failure = expectThrows(IllegalArgumentException.class, () -> engine.installApplet(AID, applet));
                        assertTrue(failure.getMessage().contains("outside target API"), failure.getMessage());
                        expectThrows(IllegalArgumentException.class, () -> engine.installExposedApplet(AID, applet));
                        continue;
                    }
                    engine.installApplet(AID, applet);
                    try (var session = engine.connect()) {
                        assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                        var result = session.transmit(new CommandAPDU(0x80, 1, 0, 0, 3));
                        assertEquals(result.getSW(), 0x9000);
                        assertEquals(result.getData(), new byte[]{3, (byte) target.versionWord(), 0});
                    }
                }
            }
        }
    }

    @Test
    public void declaredButUnavailable() throws Exception {
        try (var loader = compile(JC_3_1, "JCSystem.isArrayView(buf);")) {
            var applet = probe(loader);
            var error = expectThrows(IllegalArgumentException.class, () -> card(JC_3_1, loader).installApplet(AID, applet));
            assertTrue(error.getMessage().contains("not implemented"), error.getMessage());
        }
    }

    @Test
    public void helperReferencesCheckedBeforeInstall() throws Exception {
        try (var loader = compile(JC_3_2, "Helper.read(apdu);")) {
            var applet = probe(loader);
            var error = expectThrows(IllegalArgumentException.class, () -> card(JC_3_0_5, loader).installApplet(AID, applet));
            assertTrue(error.getMessage().contains("fixture.Helper"), error.getMessage());
            assertTrue(error.getMessage().contains("getLogicalChannelEncoding"), error.getMessage());
        }
    }

    @Test
    public void separateHelperJar() throws Exception {
        try (var original = compile(JC_3_2, "Helper.read(apdu);")) {
            var classes = Path.of(original.getURLs()[0].toURI());
            var file = classes.resolve("fixture/Helper.class");
            var jar = classes.resolve("dependency.jar");
            try (var out = new java.util.jar.JarOutputStream(Files.newOutputStream(jar))) {
                out.putNextEntry(new java.util.jar.JarEntry("fixture/Helper.class"));
                Files.copy(file, out);
                out.closeEntry();
            }
            Files.delete(file);
            try (var loader = new URLClassLoader(new URL[]{classes.toUri().toURL(), jar.toUri().toURL()},
                    original.getParent())) {
                var failure = expectThrows(IllegalArgumentException.class,
                        () -> card(JC_3_1, loader).installApplet(AID, probe(loader)));
                assertTrue(failure.getMessage().contains("fixture.Helper"));
                card(JC_3_2, loader).installApplet(AID, probe(loader));
            }
        }
    }

    @Test
    public void inlinedAlgorithmOnIndependentCards() throws Exception {
        try (var loader = compile(JC_3_0_5, """
                try {
                    MessageDigest.getInstance(MessageDigest.ALG_SHA3_256, false);
                    buf[0] = 0;
                } catch (CryptoException e) { buf[0] = (byte)e.getReason(); }
                apdu.setOutgoingAndSend((short)0, (short)1);
                """)) {
            var older = card(JC_3_0_4, loader);
            var newer = card(JC_3_0_5, loader);
            for (var engine : new JavaCardEngine[]{older, newer}) {
                engine.installApplet(AID, probe(loader));
            }
            var barrier = new java.util.concurrent.CyclicBarrier(2);
            var workers = java.util.concurrent.Executors.newFixedThreadPool(2);
            try {
                var results = new ArrayList<java.util.concurrent.Future<Void>>();
                for (var engine : new JavaCardEngine[]{older, newer}) {
                    results.add(workers.submit(() -> {
                        try (var session = engine.connect()) {
                            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                            barrier.await(10, java.util.concurrent.TimeUnit.SECONDS);
                            for (int i = 0; i < 8; i++) {
                                assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0, 1)).getData(),
                                        new byte[]{(byte) (engine == older ? CryptoException.NO_SUCH_ALGORITHM : 0)});
                            }
                        }
                        return null;
                    }));
                }
                for (var result : results) {
                    result.get(20, java.util.concurrent.TimeUnit.SECONDS);
                }
            } finally {
                workers.shutdownNow();
            }
        }
    }

    @Test
    public void transferAndReset() throws Exception {
        try (var loader = compile(JC_3_0_4, """
                if (buf[1] == 1) {
                    buf[0] = ++counter[0];
                    apdu.setOutgoingAndSend((short)0, (short)1);
                    return;
                }
                short count = apdu.setIncomingAndReceive(), pos = 0;
                short offset = apdu.getOffsetCdata();
                while (count > 0) {
                    pos = Util.arrayCopyNonAtomic(buf, offset, data, pos, count);
                    count = apdu.receiveBytes(offset);
                }
                apdu.setOutgoing();
                apdu.setOutgoingLength(pos);
                apdu.sendBytesLong(data, (short)0, pos);
                """)) {
            var engine = card(JC_3_0_4, loader);
            engine.installApplet(AID, probe(loader));
            for (int run = 0; run < 2; run++) {
                try (var session = engine.connect("T=1", true)) {
                    assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                    for (byte value = 1; value <= 2; value++) {
                        assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0, 1)).getData(), new byte[]{value});
                    }
                    var tooLarge = new CommandAPDU(0x80, 2, 0, 0, new byte[32768], 1);
                    assertEquals(session.transmit(tooLarge).getSW(), 0x6700);
                    for (int n : new int[]{1, 255, 256, 262, 5120}) {
                        byte[] payload = new byte[n];
                        new Random(n).nextBytes(payload);
                        var result = session.transmit(new CommandAPDU(0x80, 2, 0, 0, payload, n));
                        assertEquals(result.getSW(), 0x9000);
                        assertEquals(result.getData(), payload);
                    }
                }
            }
        }
    }

    @Test
    public void eventDiagnosticsAndMarker() throws Exception {
        try (var loader = compile(JC_3_0_4, """
                if (buf[1] == 1) ISOException.throwIt((short)0x6a80);
                buf[0] = (byte) (jcardruntime ? 1 : 0);
                apdu.setOutgoingAndSend((short)0, (short)1);
                """)) {
            for (boolean marker : new boolean[]{false, true}) {
                var events = new ArrayList<CardEvent>();
                var engine = new JavaCardEngine.Builder().withClassLoader(loader)
                        .withSimulatorMarker(marker).observeCommands(events::add).build();
                engine.installApplet(AID, probe(loader));
                try (var session = engine.connect()) {
                    assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                    assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0)).getSW(), 0x6a80);
                    assertEquals(session.transmit(new CommandAPDU(0x80, 2, 0, 0, 1)).getData(),
                            new byte[]{(byte) (marker ? 1 : 0)});
                }
                assertEquals(events.size(), 3);
                var failure = events.get(1);
                assertEquals(failure.command(), 2);
                assertEquals(failure.statusWord(), 0x6a80);
                assertEquals(failure.reason().intValue(), 0x6a80);
                assertTrue(failure.source().contains("fixture.Probe.process"));
                assertTrue(failure.installedAids().contains(AID.toString()));
                assertNull(events.get(2).exceptionType());
            }
        }
    }

    public static class PausedApplet extends Applet {
        public static void install(byte[] b, short off, byte len) {
            new PausedApplet().register();
        }

        @Override
        public void process(APDU apdu) {
            if (!selectingApplet()) {
                try {
                    Thread.sleep(250);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    ISOException.throwIt(ISO7816.SW_UNKNOWN);
                }
            }
        }
    }

    @Test
    public void idleTimeoutExcludesRunningCommand() {
        var engine = JavaCardEngine.create();
        engine.installApplet(AID, PausedApplet.class);
        try (var session = engine.connectFor(Duration.ofMillis(150), "T=1", true)) {
            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
            assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0)).getSW(), 0x9000);
            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
        }
    }
}
