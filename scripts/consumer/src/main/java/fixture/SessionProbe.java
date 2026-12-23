// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package fixture;

import javacard.framework.APDU;
import javacard.framework.Applet;
import javacard.framework.ISOException;
import javacard.framework.JCSystem;
import javacard.framework.Util;
import javacardx.apdu.ExtendedLength;

/** Standalone 3.0.5 fixture compiled against the reference API by verify-package.py. */
public class SessionProbe extends Applet implements ExtendedLength {
    private final byte[] count = JCSystem.makeTransientByteArray((short) 1, JCSystem.CLEAR_ON_RESET);
    private final byte[] data = new byte[5120];

    public static void install(byte[] input, short offset, byte length) {
        new SessionProbe().register();
    }

    @Override
    public void process(APDU apdu) {
        // JCardRuntime consumer probe
        if (selectingApplet()) {
            return;
        }
        byte[] buffer = apdu.getBuffer();
        if (buffer[1] == 1) {
            buffer[0] = ++count[0];
            apdu.setOutgoingAndSend((short) 0, (short) 1);
            return;
        }
        if (buffer[1] != 2) {
            ISOException.throwIt((short) 0x6D00);
        }
        short n = apdu.setIncomingAndReceive();
        short pos = 0;
        short offset = apdu.getOffsetCdata();
        if (apdu.getIncomingLength() > data.length) {
            ISOException.throwIt((short) 0x6700);
        }
        while (n > 0) {
            pos = Util.arrayCopyNonAtomic(buffer, offset, data, pos, n);
            n = apdu.receiveBytes(offset);
        }
        apdu.setOutgoing();
        apdu.setOutgoingLength(pos);
        apdu.sendBytesLong(data, (short) 0, pos);
    }
}
