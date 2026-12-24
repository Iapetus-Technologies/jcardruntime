// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package reference;

import javacard.framework.*;

public final class Probe extends Applet {
    private byte count;
    private final byte[] values = new byte[3];
    private final javacardx.security.util.MonotonicCounter sequence =
        javacardx.security.util.MonotonicCounter.getInstance((short) 1, JCSystem.MEMORY_TYPE_PERSISTENT);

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
        } else if (b[1] == 3) {
            byte[] view = JCSystem.makeByteArrayView(values, (short) 1, (short) 2,
                    (short) (JCSystem.ATTR_READABLE_VIEW | JCSystem.ATTR_WRITABLE_VIEW), null);
            view[0] = 42;
            JCSystem.beginTransaction();
            sequence.incrementBy((short) 1);
            view[0] = 99;
            JCSystem.abortTransaction();
            b[0] = values[1];
            sequence.get(b, (short) 1);
            a.setOutgoingAndSend((short) 0, (short) 2);
            return;
        } else {
            ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
        b[0] = count;
        b[1] = JCSystem.getTransactionDepth();
        a.setOutgoingAndSend((short) 0, (short) 2);
    }
}
