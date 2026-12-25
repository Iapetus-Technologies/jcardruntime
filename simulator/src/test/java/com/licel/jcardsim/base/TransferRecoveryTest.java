// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import apdu4j.core.BIBOException;
import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.*;
import javacardx.apdu.ExtendedLength;
import org.testng.annotations.Test;
import pro.javacard.engine.JavaCardEngine;

import static com.licel.jcardsim.base.SimulatorSession.Interruption.*;
import static org.testng.Assert.*;

public class TransferRecoveryTest {
    public static class Probe extends Applet implements ExtendedLength {
        private byte counter;
        private final byte[] report = JCSystem.makeTransientByteArray((short) 4, JCSystem.CLEAR_ON_RESET);
        private final byte[] payload = new byte[600];

        public static void install(byte[] b, short o, byte n) {
            new Probe().register();
        }

        @Override public void process(APDU a) {
            if (selectingApplet()) {
                return;
            }
            byte[] b = a.getBuffer();
            byte ins = b[1];
            if (ins == 0) {
                report[2] = counter;
                report[3] = JCSystem.getTransactionDepth();
                a.setOutgoing();
                a.setOutgoingLength((short) 4);
                a.sendBytesLong(report, (short) 0, (short) 4);
                return;
            }
            JCSystem.beginTransaction();
            counter++;
            try {
                short n = a.setIncomingAndReceive();
                short total = n;
                while (n > 0) {
                    n = a.receiveBytes((short) 0);
                    total += n;
                }
                if (total != a.getIncomingLength() || a.receiveBytes((short) 0) != 0) {
                    ISOException.throwIt((short) 0x6F01);
                }
                if (ins == 2) {
                    a.setOutgoingNoChaining();
                } else {
                    a.setOutgoing();
                }
                short size = ins == 1 ? (short) 2 : (short) 600;
                payload[0] = (byte) (a.isCommandChainingCLA() ? 1 : 0);
                a.setOutgoingLength(size);
                a.sendBytesLong(payload, (short) 0, size);
                JCSystem.abortTransaction();
            } catch (APDUException e) {
                report[0] = (byte) e.getReason();
                report[1] = a.getCurrentState();
                if (e.getReason() == APDUException.BAD_LENGTH) {
                    ISOException.throwIt((short) 0x6700);
                }
                try {
                    a.setOutgoing();
                } catch (APDUException blocked) {
                    if (blocked.getReason() == APDUException.ILLEGAL_USE) {
                        return;
                    }
                }
                report[0] = 0;
            }
        }
    }

    public static class ShortProbe extends Applet {
        public static void install(byte[] b, short o, byte n) {
            new ShortProbe().register();
        }

        @Override public void process(APDU a) {
            if (selectingApplet()) {
                return;
            }
            byte[] b = a.getBuffer();
            short requested = Util.getShort(b, (short) 2);
            short le = b[1] == 1 ? a.setOutgoingNoChaining() : a.setOutgoing();
            try {
                a.setOutgoingLength(requested);
            } catch (APDUException error) {
                if (error.getReason() == APDUException.BAD_LENGTH) {
                    ISOException.throwIt((short) 0x6700);
                }
                throw error;
            }
            if (le < requested) {
                ISOException.throwIt((short) (0x6C00 | (requested & 255)));
            }
            a.sendBytes((short) 0, requested);
        }
    }

    @Test
    public void shortAppletResponseLimits() {
        var card = JavaCardEngine.create();
        var aid = AIDUtil.create("010203040506");
        card.installApplet(aid, ShortProbe.class);
        for (var protocol : new String[]{"T=0", "T=1"}) {
            try (var s = card.connect(protocol, true)) {
                assertEquals(s.transmit(AIDUtil.select(aid)).getSW(), 0x9000);
                int max = protocol.equals("T=0") ? 256 : 252;
                assertEquals(s.transmit(new CommandAPDU(0x80, 1, max >> 8, max & 255, 256)).getData().length, max);
                int over = max + 1;
                assertEquals(s.transmit(new CommandAPDU(0x80, 1, over >> 8, over & 255, 256)).getSW(), 0x6700);
                assertEquals(s.transmit(new CommandAPDU(0x80, 0, 1, 1, 256)).getSW(), 0x6700);
                assertEquals(s.transmit(new CommandAPDU(0x80, 0, 0, 2, 257)).getSW(), 0x6700);
                assertEquals(s.transmit(new CommandAPDU(0x80, 0, 0, 2, 1)).getSW(), 0x6C02);
                assertEquals(s.transmit(new CommandAPDU(0x80, 0, 0, 2, 2)).getSW(), 0x9000);
            }
        }
    }

    private void interrupt(SimulatorSession session, SimulatorSession.Interruption fault,
                           CommandAPDU command, int skip, short reason, byte state) {
        var failure = expectThrows(BIBOException.class, () -> session.transceive(command.getBytes(), fault, skip));
        assertEquals(((APDUException) failure.getCause()).getReason(), reason);
        assertEquals(session.transceive(new CommandAPDU(0x80, 0, 0, 0, 4).getBytes()),
                new byte[]{(byte) reason, state, 0, 0, (byte) 0x90, 0});
    }

    @Test
    public void interruptedCoalescedRead() {
        var card = new JavaCardEngine.Builder().withApduBufferSize(4096).withCoalescedT1Receives(true).build();
        var aid = AIDUtil.create("010203040506");
        card.installApplet(aid, Probe.class);
        var large = new CommandAPDU(0x90, 3, 0, 0, new byte[600], 600);
        try (var session = (SimulatorSession) card.connect("T=1", true)) {
            assertEquals(session.transmit(AIDUtil.select(aid)).getSW(), 0x9000);
            interrupt(session, T1_ABORT_RECEIVE, large, 1, APDUException.T1_IFD_ABORT, APDU.STATE_ERROR_T1_IFD_ABORT);
            assertEquals(session.transmit(large).getData().length, 600);
        }
    }

    @Test
    public void interruptedCommands() {
        var card = new JavaCardEngine.Builder().build();
        var aid = AIDUtil.create("010203040506");
        card.installApplet(aid, Probe.class);
        var large = new CommandAPDU(0x90, 3, 0, 0, new byte[600], 600);
        var small = new CommandAPDU(0x80, 1, 0, 0, new byte[10], 2);
        try (var s = (SimulatorSession) card.connect("T=1", true)) {
            assertEquals(s.transmit(AIDUtil.select(aid)).getSW(), 0x9000);
            interrupt(s, T1_ABORT_RECEIVE, large, 1, APDUException.T1_IFD_ABORT, APDU.STATE_ERROR_T1_IFD_ABORT);
            interrupt(s, T1_ABORT_SEND, large, 1, APDUException.T1_IFD_ABORT, APDU.STATE_ERROR_T1_IFD_ABORT);
            var result = s.transmit(large);
            assertEquals(result.getData().length, 600);
            assertEquals(result.getData()[0], 1);
            assertEquals(s.transmit(small).getData()[0], 0);
            assertEquals(s.transmit(new CommandAPDU(0x80, 2, 0, 0, 600)).getSW(), 0x6700);
        }
        try (var s = (SimulatorSession) card.connect("T=0", true)) {
            assertEquals(s.transmit(AIDUtil.select(aid)).getSW(), 0x9000);
            interrupt(s, T0_NO_GET_RESPONSE, small, 0, APDUException.NO_T0_GETRESPONSE, APDU.STATE_ERROR_NO_T0_GETRESPONSE);
            interrupt(s, T0_NO_REISSUE, new CommandAPDU(0x80, 1, 0, 0, 1), 0,
                    APDUException.NO_T0_REISSUE, APDU.STATE_ERROR_NO_T0_REISSUE);
            assertEquals(s.transmit(small).getSW(), 0x9000);
        }
    }
}
