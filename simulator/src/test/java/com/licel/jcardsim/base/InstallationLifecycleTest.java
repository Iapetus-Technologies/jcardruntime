// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.*;
import javacard.security.AESKey;
import javacard.security.KeyBuilder;
import org.testng.annotations.Test;
import pro.javacard.engine.JavaCardEngine;
import pro.javacard.engine.JavaCardEngineException;

import static org.testng.Assert.*;

public class InstallationLifecycleTest {
    private static final AID FIRST = AIDUtil.create("010203040501");
    private static final AID SECOND = AIDUtil.create("010203040502");

    public static class Probe extends Applet implements AppletEvent {
        private final byte[] reset = JCSystem.makeTransientByteArray((short) 1, JCSystem.CLEAR_ON_RESET);
        private final byte[] deselect = JCSystem.makeTransientByteArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
        private final OwnerPIN pin = new OwnerPIN((byte) 3, (byte) 1);
        private final AESKey key = (AESKey) KeyBuilder.buildKey(KeyBuilder.TYPE_AES_TRANSIENT_DESELECT,
                KeyBuilder.LENGTH_AES_128, false);
        private byte mode;

        public static void install(byte[] b, short off, byte len) {
            Probe probe = new Probe();
            probe.mode = b[(short) (off + (len & 255) - 1)];
            if (probe.mode == 1) {
                return;
            }
            if (probe.mode == 2) {
                JCSystem.beginTransaction();
                ISOException.throwIt((short) 0x6A80);
            }
            probe.register();
            switch (probe.mode) {
                case 3 -> ISOException.throwIt((short) 0x6A80);
                case 4 -> probe.register();
                case 5 -> JCSystem.beginTransaction();
                default -> { }
            }
        }

        @Override
        public void uninstall() {
            if (mode == 6 || mode == 7) {
                JCSystem.beginTransaction();
                if (mode == 7) {
                    ISOException.throwIt((short) 0x6A80);
                }
            }
        }

        @Override
        public boolean select() {
            if (mode == 8) {
                mode = 0;
                deselect[0] = 42;
                return false;
            }
            return true;
        }

        @Override
        public void process(APDU apdu) {
            if (selectingApplet()) {
                return;
            }
            byte[] b = apdu.getBuffer();
            if (b[1] == 1) {
                pin.update(b, (short) 0, (byte) 1);
                pin.check(b, (short) 0, (byte) 1);
                key.setKey(b, (short) 0);
                reset[0] = deselect[0] = 1;
            }
            b[0] = reset[0];
            b[1] = deselect[0];
            b[2] = (byte) (pin.isValidated() ? 1 : 0);
            b[3] = (byte) (key.isInitialized() ? 1 : 0);
            apdu.setOutgoingAndSend((short) 0, (short) 4);
        }
    }

    @Test
    public void failedInstallationAllowsRetry() {
        var card = (Simulator) new JavaCardEngine.Builder().build();
        card.installApplet(FIRST, Probe.class);
        var original = card.gp().lookup(FIRST);
        var counter = card.gp().getUpdateCounterBytes();
        for (byte mode = 1; mode <= 5; mode++) {
            byte[] data = {mode};
            assertThrows(JavaCardEngineException.class, () -> card.installApplet(SECOND, Probe.class, data));
            assertNull(card.gp().lookup(SECOND), "mode " + mode);
            assertSame(card.gp().lookup(FIRST), original);
            assertEquals(card.gp().getUpdateCounterBytes(), counter);
            assertEquals(card.getTransactionDepth(), 0, "mode " + mode);
        }
        card.installApplet(SECOND, Probe.class);
        var installed = card.gp().lookup(SECOND);
        assertNotNull(installed);
        assertThrows(JavaCardEngineException.class, () -> card.installApplet(SECOND, Probe.class));
        assertSame(card.gp().lookup(SECOND), installed);
    }

    @Test
    public void uninstallCleanupPreservesSibling() {
        var card = (Simulator) new JavaCardEngine.Builder().build();
        card.installApplet(FIRST, Probe.class);
        for (byte mode : new byte[]{6, 7}) {
            // Exercise both a sibling in the same package and a distinct context.
            var target = mode == 6 ? SECOND : AIDUtil.create("010203040602");
            card.installApplet(target, Probe.class, new byte[]{mode});
            try (var session = card.connect()) {
                assertEquals(session.transmit(AIDUtil.select(FIRST)).getSW(), 0x9000);
                assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0, 4)).getData(), new byte[]{1, 1, 1, 1});
                assertThrows(JavaCardEngineException.class, () -> card.deleteApplet(target));
                assertNull(card.gp().lookup(target));
                assertEquals(card.getTransactionDepth(), 0);
                assertEquals(session.transmit(new CommandAPDU(0x80, 0, 0, 0, 4)).getData(), new byte[]{1, 1, 1, 1});
            }
        }
    }

    @Test
    public void selectionAndResetLifetime() {
        var card = new JavaCardEngine.Builder().build();
        card.installApplet(FIRST, Probe.class);
        card.installApplet(SECOND, Probe.class, new byte[]{8});
        var read = new CommandAPDU(0x80, 0, 0, 0, 4);
        // The reset flag applies when this session closes.
        try (var session = card.connect("T=1", true)) {
            assertEquals(session.transmit(AIDUtil.select(FIRST)).getSW(), 0x9000);
            assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0, 4)).getData(), new byte[]{1, 1, 1, 1});
            assertEquals(session.transmit(AIDUtil.select(SECOND)).getSW(), 0x6999);
            assertEquals(session.transmit(AIDUtil.select(SECOND)).getSW(), 0x9000);
            assertEquals(session.transmit(read).getData(), new byte[4]);
            assertEquals(session.transmit(AIDUtil.select(FIRST)).getSW(), 0x9000);
            assertEquals(session.transmit(read).getData(), new byte[]{1, 0, 1, 0});
        }
        try (var session = card.connect("T=1", true)) {
            assertEquals(session.transmit(AIDUtil.select(FIRST)).getSW(), 0x9000);
            assertEquals(session.transmit(read).getData(), new byte[4]);
        }
    }
}
