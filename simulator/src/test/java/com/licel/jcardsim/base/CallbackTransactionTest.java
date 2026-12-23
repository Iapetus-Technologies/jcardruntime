// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.*;
import org.testng.annotations.Test;
import pro.javacard.engine.CardEvent;
import pro.javacard.engine.JavaCardEngine;

import java.util.ArrayList;

import static org.testng.Assert.assertEquals;

public class CallbackTransactionTest {
    private static final AID AID = AIDUtil.create("010203040506");

    public static class Probe extends Applet {
        private final byte[] reset = JCSystem.makeTransientByteArray((short) 1, JCSystem.CLEAR_ON_RESET);
        private final byte[] deselect = JCSystem.makeTransientByteArray((short) 1, JCSystem.CLEAR_ON_DESELECT);
        private byte reject;

        public static void install(byte[] input, short offset, byte length) {
            new Probe().register();
        }

        @Override
        public boolean select() {
            byte mode = reject;
            reject = 0;
            if (mode != 0) {
                JCSystem.beginTransaction();
                if (mode == 7) {
                    ISOException.throwIt((short) 0x6A80);
                }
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
            byte ins = b[1];
            if (ins == 0) {
                b[0] = JCSystem.getTransactionDepth();
                b[1] = ++reset[0];
                b[2] = ++deselect[0];
                apdu.setOutgoingAndSend((short) 0, (short) 3);
                return;
            }
            if (ins == 6 || ins == 7) {
                reject = ins;
                return;
            }
            JCSystem.beginTransaction();
            switch (ins) {
                case 1 -> apdu.setOutgoingAndSend((short) 0, (short) 1);
                case 2 -> ISOException.throwIt((short) 0x6A80);
                case 3 -> SystemException.throwIt(SystemException.ILLEGAL_VALUE);
                case 4 -> JCSystem.abortTransaction();
                case 5 -> JCSystem.commitTransaction();
                default -> ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
            }
        }
    }

    @Test
    public void commandExit() {
        var events = new ArrayList<CardEvent>();
        var card = new JavaCardEngine.Builder().observeCommands(events::add).build();
        card.installApplet(AID, Probe.class);
        try (var session = card.connect()) {
            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
            int[] expected = {0x6F00, 0x6A80, 0x6F00, 0x9000, 0x9000};
            for (int i = 0; i < expected.length; i++) {
                var result = session.transmit(new CommandAPDU(0x80, i + 1, 0, 0, 1));
                assertEquals(result.getSW(), expected[i]);
                assertEquals(result.getData().length, 0);
                var event = events.get(events.size() - 1);
                assertEquals(event.statusWord(), expected[i]);
                assertEquals(event.transactionDepth(), 0);
                byte count = (byte) (i + 1);
                assertEquals(session.transmit(new CommandAPDU(0x80, 0, 0, 0, 3)).getData(), new byte[]{0, count, count});
            }
        }
    }

    @Test
    public void rejectedSelectionAndTransientLifetime() {
        var events = new ArrayList<CardEvent>();
        var card = new JavaCardEngine.Builder().observeCommands(events::add).build();
        card.installApplet(AID, Probe.class);
        var read = new CommandAPDU(0x80, 0, 0, 0, 3);
        for (int mode : new int[]{6, 7}) {
            try (var session = card.connect("T=1", true)) {
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(read).getData(), new byte[]{0, 1, 1});
                assertEquals(session.transmit(new CommandAPDU(0x80, mode, 0, 0)).getSW(), 0x9000);
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x6999);
                assertEquals(events.get(events.size() - 1).transactionDepth(), 0);
                assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
                assertEquals(session.transmit(read).getData(), new byte[]{0, 2, 1});
            }
        }
    }
}
