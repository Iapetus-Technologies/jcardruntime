// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import com.licel.jcardsim.smartcardio.CardSimulator;
import com.licel.jcardsim.utils.AIDUtil;
import com.licel.jcardsim.utils.ByteUtil;
import javacard.framework.AID;
import javacard.framework.APDU;
import javacard.framework.Applet;
import org.testng.annotations.Test;

import javax.smartcardio.CommandAPDU;

import static org.testng.Assert.*;

public class LegacySimulatorTest {
    private static final AID AID1 = AIDUtil.create("D0000CAFE001");

    public static class Probe extends Applet {
        private final byte[] installed = new byte[4];

        public static void install(byte[] data, short offset, byte length) {
            var app = new Probe();
            app.installed[0] = (byte) offset;
            app.installed[1] = length;
            app.installed[2] = data[offset];
            app.installed[3] = data[(short) (offset + (length & 255) - 1)];
            app.register();
        }

        public void process(APDU apdu) {
            if (!selectingApplet()) {
                apdu.setOutgoing();
                apdu.setOutgoingLength((short) 4);
                apdu.sendBytesLong(installed, (short) 0, (short) 4);
            }
        }
    }

    @Test
    public void rawInstallAndSelection() {
        var card = new CardSimulator();
        byte[] data = new byte[132];
        data[2] = 42;
        data[129] = 17;
        assertEquals(card.loadApplet(AID1, Probe.class), AID1);
        assertThrows(IndexOutOfBoundsException.class,
                () -> card.installApplet(AID1, Probe.class, data, (short) 5, (byte) 128));
        card.installApplet(AID1, Probe.class, data, (short) 2, (byte) 128);
        card.changeProtocol("T=1");
        assertThrows(IllegalArgumentException.class, () -> card.changeProtocol("invalid"));
        assertEquals(card.getProtocol(), "T=1");
        assertTrue(card.selectApplet(AID1));
        var response = card.transmitCommand(new CommandAPDU(0x80, 1, 0, 0, 4));
        assertEquals(response.getSW(), 0x9000);
        assertEquals(ByteUtil.hexString(response.getData()), "02802A11");
        card.reset();
        ByteUtil.requireSW(card.selectAppletWithResult(AID1), (short) 0x9000);
    }

    @Test(timeOut = 10000)
    public void activeSessionDoesNotDeadlock() {
        var card = new Simulator();
        card.installApplet(AID1, Probe.class);
        try (var session = card.connect()) {
            assertThrows(IllegalStateException.class, card::reset);
            assertThrows(IllegalStateException.class, () -> card.selectApplet(AID1));
            assertEquals(session.transmit(AIDUtil.select(AID1)).getSW(), 0x9000);
        }
        ByteUtil.requireSW(card.transmitCommand(AIDUtil.selectBytes(AID1)), 0x9000);
    }

    @Test
    public void helpers() {
        var bytes = ByteUtil.byteArray("00 ab CD 90 00");
        assertEquals(ByteUtil.hexString(bytes, 1, 2), "ABCD");
        assertEquals(ByteUtil.hex(bytes), "00abcd9000");
        assertThrows(AssertionError.class, () -> ByteUtil.requireSW(bytes, 0x6A82));
        assertEquals(AIDUtil.select(AIDUtil.toString(AID1)), AIDUtil.selectCommand(AID1).getBytes());
    }
}
