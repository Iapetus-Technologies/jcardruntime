// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package reference;

import javacard.framework.*;

public final class Probe extends Applet {
    private byte count;

    public static void install(byte[] b, short off, byte len) {
        new Probe().register();
    }

    public void process(APDU a) {
        if (selectingApplet()) return;
        byte[] b = a.getBuffer();
        if (b[1] == 1) {
            JCSystem.beginTransaction();
            count++;
            JCSystem.abortTransaction();
        } else if (b[1] == 2) {
            count++;
        } else {
            ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
        b[0] = count;
        b[1] = JCSystem.getTransactionDepth();
        a.setOutgoingAndSend((short) 0, (short) 2);
    }
}
