// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.*;
import javacardx.security.SensitiveResult;
import org.testng.annotations.Test;
import pro.javacard.engine.JavaCardEngine;
import pro.javacard.engine.JavaCardEngineException;
import pro.javacard.engine.globalplatform.CardProfile;

import static org.testng.Assert.*;

public class ContextMemoryTest {
    private static final AID SERVER = AIDUtil.create("010203040501");
    private static final AID CLIENT = AIDUtil.create("010203040601");

    public interface Service extends Shareable {
        byte[] get(byte mode);
        Object object(byte mode);
        void accept(Object value);
    }

    public static class Probe extends Applet implements Service {
        private static final byte[] shared = {42};
        private final byte[] data = {7, 8};
        private final byte[] reset = JCSystem.makeTransientByteArray((short) 2, JCSystem.CLEAR_ON_RESET);
        private final byte[] deselect = JCSystem.makeTransientByteArray((short) 2, JCSystem.CLEAR_ON_DESELECT);
        private final int[] numbers = new int[1];
        private final Probe[] refs = new Probe[1];
        private Service cached;

        public static void install(byte[] b, short off, byte len) {
            new Probe().register();
            if (b[off + len - 1] == 9) {
                ISOException.throwIt((short) 0x6A80);
            }
        }

        @Override
        public Shareable getShareableInterfaceObject(AID client, byte parameter) {
            return this;
        }

        @Override public void accept(Object value) {
            if (value instanceof byte[] bytes) {
                bytes[0]++;
            }
        }

        @Override public Object object(byte mode) {
            if (mode == 8) {
                return new PrivateData();
            }
            if (mode == 9) {
                return javacard.security.KeyBuilder.buildKey(
                        javacard.security.KeyBuilder.TYPE_AES, (short) 128, false);
            }
            if (SensitiveArrays.isIntegritySensitiveArraysSupported()) {
                return null;
            }
            try {
                SensitiveResult.assertTrue();
            } catch (UnsupportedOperationException unavailable) {
                try {
                    SensitiveArrays.clearArray(data);
                } catch (SystemException denied) {
                    if (denied.getReason() == SystemException.ILLEGAL_VALUE) {
                        return data;
                    }
                }
            }
            return null;
        }

        @Override
        public byte[] get(byte mode) {
            if (mode == 2) {
                return reset;
            }
            if (mode == 3) {
                deselect[0] = 1;
            }
            if (mode == 4) {
                return (byte[]) JCSystem.makeGlobalArray(JCSystem.ARRAY_TYPE_BYTE, (short) 1);
            }
            return data;
        }

        @Override
        public void process(APDU apdu) {
            if (selectingApplet()) {
                return;
            }
            byte[] b = apdu.getBuffer();
            byte mode = b[1];
            if (mode == 0) {
                refs[0] = this;
                numbers[0] = shared[0];
                b[0] = (byte) refs[0].numbers[0];
            } else {
                if (cached == null) {
                    short size = apdu.setIncomingAndReceive();
                    cached = (Service) JCSystem.getAppletShareableInterfaceObject(
                            JCSystem.lookupAID(b, apdu.getOffsetCdata(), (byte) size), (byte) 0);
                }
                try {
                    if (mode == 8 || mode == 9) {
                        cached.object(mode);
                        return;
                    }
                    if (mode == 10) {
                        cached.accept(new PrivateData());
                        return;
                    }
                    if (mode == 11) {
                        if (cached.object(mode) == null) {
                            ISOException.throwIt((short) 0x6F01);
                        }
                        return;
                    }
                    byte[] foreign = cached.get(mode);
                    switch (mode) {
                        case 5 -> foreign[0] = 0;
                        case 6 -> Util.arrayCopyNonAtomic(foreign, (short) 0, b, (short) 0, (short) 1);
                        case 7 -> b[0] = (byte) foreign.length;
                        default -> b[0] = foreign[0];
                    }
                } catch (SecurityException denied) {
                    ISOException.throwIt((short) 0x6982);
                }
            }
            apdu.setOutgoingAndSend((short) 0, (short) 1);
        }
    }

    public static class ViewClient extends Applet {
        public static void install(byte[] b, short off, byte len) {
            new ViewClient().register();
        }

        @Override
        public void process(APDU apdu) {
            if (selectingApplet()) {
                return;
            }
            byte[] buf = apdu.getBuffer();
            short size = apdu.setIncomingAndReceive();
            Service service = (Service) JCSystem.getAppletShareableInterfaceObject(
                    JCSystem.lookupAID(buf, apdu.getOffsetCdata(), (byte) size), (byte) 0);
            byte[] local = {1, 2, 3};
            byte[] view = JCSystem.makeByteArrayView(local, (short) 1, (short) 1, (short) 3, service);
            service.accept(view);
            if (local[1] != 3) {
                ISOException.throwIt((short) 0x6F01);
            }
            try {
                buf[0] = view[0];
                ISOException.throwIt((short) 0x6F02);
            } catch (SecurityException expected) {
                // Only the recipient may access this view.
            }
        }
    }

    @Test
    public void recipientView() {
        var card = new JavaCardEngine.Builder().withJavaCardVersion(pro.javacard.engine.JavaCardVersion.JC_3_1).build();
        card.installApplet(SERVER, Probe.class);
        card.installApplet(CLIENT, ViewClient.class);
        try (var session = card.connect()) {
            assertEquals(session.transmit(AIDUtil.select(CLIENT)).getSW(), 0x9000);
            assertEquals(session.transmit(new CommandAPDU(0x80, 1, 0, 0, AIDUtil.bytes(SERVER))).getSW(), 0x9000);
        }
    }

    public static class PrivateData { }

    public static class Storage extends Applet {
        private static Object retained;
        private Object ref;
        private final Object[] slots = new Object[1];

        public static void install(byte[] b, short off, byte len) {
            new Storage().register();
        }

        @Override public void process(APDU a) {
            if (selectingApplet()) {
                return;
            }
            try {
                switch (a.getBuffer()[1]) {
                    case 1 -> retained = a.getBuffer();
                    case 2 -> ref = a;
                    case 3 -> slots[0] = JCSystem.makeGlobalArray(JCSystem.ARRAY_TYPE_BYTE, (short) 4);
                    case 4 -> retained = new byte[17];
                    case 5 -> {
                        retained = null;
                        if (!JCSystem.isObjectDeletionSupported()) {
                            ISOException.throwIt((short) 0x6F01);
                        }
                        JCSystem.requestObjectDeletion();
                    }
                }
            } catch (SecurityException denied) {
                ISOException.throwIt((short) 0x6982);
            }
        }
    }

    @Test
    public void temporaryReferencesAndReclamation() {
        var card = (Simulator) JavaCardEngine.create();
        var memory = card.getTransientMemory();
        int baseline = memory.getSumPersistent();
        for (int round = 0; round < 2; round++) {
            card.installApplet(SERVER, Storage.class);
            try (var session = card.connect("T=1", true)) {
                assertEquals(session.transmit(AIDUtil.select(SERVER)).getSW(), 0x9000);
                for (int mode = 1; mode <= 3; mode++) {
                    assertEquals(session.transmit(new CommandAPDU(0x80, mode, 0, 0)).getSW(), 0x6982);
                }
                assertEquals(session.transmit(new CommandAPDU(0x80, 4 + round, 0, 0)).getSW(), 0x9000);
                assertEquals(memory.getSumPersistent(), baseline + 2 + (round == 0 ? 17 : 0));
            }
            card.deleteApplet(SERVER);
            assertEquals(memory.getSumPersistent(), baseline + (round == 0 ? 17 : 0));
        }
    }

    @Test
    public void sensitiveDiagnosticsAcrossCallbackAndReset() {
        var card = JavaCardEngine.create();
        card.installApplet(SERVER, Probe.class);
        card.installApplet(CLIENT, Probe.class);
        for (int i = 0; i < 2; i++) {
            try (var session = card.connect("T=1", true)) {
                assertEquals(session.transmit(AIDUtil.select(CLIENT)).getSW(), 0x9000);
                assertEquals(session.transmit(new CommandAPDU(0x80, 11, 0, 0, AIDUtil.bytes(SERVER))).getSW(), 0x9000);
            }
        }
    }

    public static class MarkerProbe extends Applet {
        public static boolean jcardengine;

        public static void install(byte[] b, short off, byte len) {
            new MarkerProbe().register();
        }

        @Override
        public boolean select() {
            return jcardengine;
        }

        @Override
        public void process(APDU apdu) {
            // Selection alone exercises the upstream marker.
        }
    }

    @Test
    public void upstreamMarkerRequiresOptIn() {
        for (boolean enabled : new boolean[]{false, true}) {
            var card = new JavaCardEngine.Builder().withSimulatorMarker(enabled).build();
            card.installApplet(SERVER, MarkerProbe.class);
            try (var session = card.connect()) {
                assertEquals(session.transmit(AIDUtil.select(SERVER)).getSW(), enabled ? 0x9000 : 0x6999);
            }
        }
    }

    @Test
    public void privateAndGlobalArrays() {
        var card = JavaCardEngine.create();
        card.installApplet(SERVER, Probe.class);
        card.installApplet(CLIENT, Probe.class);
        try (var session = card.connect()) {
            assertEquals(session.transmit(AIDUtil.select(CLIENT)).getSW(), 0x9000);
            for (int mode : new int[]{1, 2, 3, 5, 6, 7, 8, 9, 10, 4}) {
                var result = session.transmit(new CommandAPDU(0x80, mode, 0, 0, AIDUtil.bytes(SERVER), 1));
                assertEquals(result.getSW(), mode == 4 ? 0x9000 : 0x6982, "mode " + mode);
            }
            card.deleteApplet(SERVER);
            assertEquals(session.transmit(new CommandAPDU(0x80, 4, 0, 0, 1)).getSW(), 0x6982);
        }
    }

    @Test
    public void reclaimAndRetain() {
        var defaults = CardProfile.DEFAULT;
        var settings = new CardProfile("small", defaults.issuerAid(), defaults.cplc(), "", true, 255, false, 9, 2, 2);
        var card = (Simulator) new JavaCardEngine.Builder().withCardProfile(settings).build();
        var memory = card.getTransientMemory();
        assertThrows(JavaCardEngineException.class, () -> card.installApplet(SERVER, Probe.class, new byte[]{9}));
        assertEquals(memory.getAvailablePersistentMemory(), 8);
        assertEquals(memory.getAvailableTransientResetMemory(), 2);
        assertEquals(memory.getAvailableTransientDeselectMemory(), 2);
        for (int attempt = 0; attempt < 2; attempt++) {
            card.installApplet(SERVER, Probe.class);
            assertEquals(memory.getAvailablePersistentMemory(), 0);
            assertEquals(memory.getAvailableTransientResetMemory(), 0);
            assertEquals(memory.getAvailableTransientDeselectMemory(), 0);
            try (var session = card.connect()) {
                assertEquals(session.transmit(AIDUtil.select(SERVER)).getSW(), 0x9000);
                assertEquals(session.transmit(new CommandAPDU(0x80, 0, 0, 0, 1)).getData(), new byte[]{42});
            }
            card.deleteApplet(SERVER);
            assertEquals(memory.getAvailablePersistentMemory(), 8);
        }
    }

    @Test
    public void exhaustedPoolsAndSensitiveDiagnostics() {
        var d = CardProfile.DEFAULT;
        var card = (Simulator) new JavaCardEngine.Builder().withCardProfile(
                new CardProfile("tiny", d.issuerAid(), d.cplc(), "", true, 255, false, 1, 1, 1)).build();
        var scope = card.asCurrent();
        try (scope) {
            assertThrows(OutOfMemoryError.class, () -> Simulator.__allocate_bytes(2));
            var error = expectThrows(SystemException.class,
                    () -> JCSystem.makeTransientShortArray((short) 1, JCSystem.CLEAR_ON_RESET));
            assertEquals(error.getReason(), SystemException.NO_TRANSIENT_SPACE);
            assertEquals(JCSystem.getAvailableMemory(JCSystem.MEMORY_TYPE_TRANSIENT_RESET), 1);
            assertEquals(JCSystem.getAvailableMemory(JCSystem.MEMORY_TYPE_PERSISTENT), 1);
            assertFalse(SensitiveArrays.isIntegritySensitiveArraysSupported());
            byte[] ordinary = {7};
            assertThrows(SystemException.class, () -> SensitiveArrays.assertIntegrity(ordinary));
            assertThrows(SystemException.class, () -> SensitiveArrays.clearArray(ordinary));
            assertEquals(ordinary[0], 7);
            assertThrows(UnsupportedOperationException.class, SensitiveResult::assertTrue);
            card.reset();
            assertThrows(UnsupportedOperationException.class, SensitiveResult::assertTrue);
        }
    }
}
