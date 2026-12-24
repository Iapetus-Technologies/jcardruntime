// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.*;
import org.testng.annotations.Test;
import pro.javacard.engine.JavaCardEngine;

import static org.testng.Assert.*;

public class PersistentTransactionTest {
    public static class Probe extends Applet {
        private static short total;
        private byte count;
        private Object link;
        private final Object[] slots = new Object[1];
        private final byte[] data = new byte[7];
        private final short[] numbers = new short[1];
        private final boolean[] flags = new boolean[1];
        private final byte[] scratch = JCSystem.makeTransientByteArray((short) 1, JCSystem.CLEAR_ON_RESET);

        public static void install(byte[] input, short off, byte len) {
            new Probe().register();
        }

        @Override
        public void process(APDU apdu) {
            if (selectingApplet()) {
                return;
            }
            byte[] b = apdu.getBuffer();
            byte ins = b[1];
            if (ins == 0) {
                b[0] = count;
                b[1] = (byte) total;
                b[2] = (byte) numbers[0];
                b[3] = (byte) (flags[0] ? 1 : 0);
                b[4] = (byte) (link == this ? 1 : 0);
                b[5] = (byte) (slots[0] == this ? 1 : 0);
                b[6] = scratch[0];
                Util.arrayCopyNonAtomic(data, (short) 0, b, (short) 7, (short) 7);
                apdu.setOutgoingAndSend((short) 0, (short) 14);
                return;
            }
            JCSystem.beginTransaction();
            count++;
            count++;
            total++;
            numbers[0]++;
            flags[0] = true;
            link = this;
            slots[0] = this;
            scratch[0]++;
            data[0] = 9;
            Util.arrayCopy(data, (short) 0, data, (short) 1, (short) 1);
            Util.setShort(data, (short) 2, (short) 0x0405);
            Util.arrayFill(data, (short) 6, (short) 1, (byte) 8);
            Util.arrayFillNonAtomic(data, (short) 4, (short) 1, (byte) 6);
            Util.arrayCopyNonAtomic(data, (short) 4, data, (short) 5, (short) 1);
            if (ins == 1) {
                JCSystem.abortTransaction();
            } else if (ins == 2) {
                JCSystem.commitTransaction();
            } else if (ins == 3) {
                ISOException.throwIt((short) 0x6A80);
            }
        }
    }

    @Test
    public void persistentAndTransientWrites() {
        var aid = AIDUtil.create("010203040506");
        var card = new JavaCardEngine.Builder().build();
        card.installApplet(aid, Probe.class);
        var read = new CommandAPDU(0x80, 0, 0, 0, 14);
        try (var session = card.connect("T=1", true)) {
            assertEquals(session.transmit(AIDUtil.select(aid)).getSW(), 0x9000);
            int[] modes = {1, 3, 4, 2, 1};
            int[] status = {0x9000, 0x6A80, 0x6F00, 0x9000, 0x9000};
            for (int i = 0; i < modes.length; i++) {
                assertEquals(session.transmit(new CommandAPDU(0x80, modes[i], 0, 0)).getSW(), status[i]);
                byte[] expected = i < 3 ? new byte[14] : new byte[]{2, 1, 1, 1, 1, 1, 0, 9, 9, 4, 5, 6, 6, 8};
                expected[6] = (byte) (i + 1);
                expected[11] = expected[12] = 6;
                assertEquals(session.transmit(read).getData(), expected, "step " + i);
            }
        }
        try (var session = card.connect()) {
            assertEquals(session.transmit(AIDUtil.select(aid)).getSW(), 0x9000);
            assertEquals(session.transmit(read).getData(), new byte[]{2, 1, 1, 1, 1, 1, 0, 9, 9, 4, 5, 6, 6, 8});
        }
    }

    @Test
    public void allocationAndLibraryVector() {
        var card = (Simulator) JavaCardEngine.create();
        var aid = AIDUtil.create("010203040506");
        card.installApplet(aid, TransactionVector.class);
        var memory = card.getTransientMemory();
        try (var session = card.connect()) {
            assertEquals(session.transmit(AIDUtil.select(aid)).getSW(), 0x9000);
            int before = memory.getSumPersistent();
            for (int i = 0; i < 3; i++) {
                assertEquals(session.transceive(new CommandAPDU(0x80, 1, 0, 0, 8).getBytes()),
                        new byte[]{0, 0, 0, 0, 9, 0, 5, 0, (byte) 0x90, 0});
                assertEquals(memory.getSumPersistent(), before);
            }
        }
    }

    @Test
    public void capacityAndResetDuringTransaction() {
        var card = (Simulator) new JavaCardEngine.Builder().build();
        var scope = card.asCurrent();
        try (scope) {
            short max = JCSystem.getMaxCommitCapacity();
            var buffer = new byte[max];
            var extra = new byte[]{1, 2};
            JCSystem.beginTransaction();
            Util.setShort(buffer, (short) 0, (short) 123);
            Util.setShort(buffer, (short) 0, (short) 456);
            assertEquals(JCSystem.getUnusedCommitCapacity(), max - 2);
            Util.arrayCopy(buffer, (short) 0, buffer, (short) 2, (short) (max - 3));
            assertEquals(JCSystem.getUnusedCommitCapacity(), 1);
            var error = expectThrows(TransactionException.class, () -> Util.setShort(extra, (short) 0, (short) 0));
            assertEquals(error.getReason(), TransactionException.BUFFER_FULL);
            assertEquals(extra, new byte[]{1, 2});
            assertEquals(JCSystem.getUnusedCommitCapacity(), 1);
            Util.arrayFill(extra, (short) 1, (short) 1, (byte) 3);
            assertEquals(JCSystem.getUnusedCommitCapacity(), 0);
            assertThrows(TransactionException.class, () -> Util.arrayCopy(buffer, (short) 0, extra, (short) 0, (short) 2));
            assertEquals(extra, new byte[]{1, 3});
            Util.arrayCopyNonAtomic(new byte[]{9}, (short) 0, extra, (short) 0, (short) 1);
            card.reset();
            assertEquals(extra, new byte[]{9, 2});
            assertEquals(buffer, new byte[max]);
            assertEquals(JCSystem.getTransactionDepth(), 0);
            assertEquals(JCSystem.getUnusedCommitCapacity(), max);
        }
    }
}
