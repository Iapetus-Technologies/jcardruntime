// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import javacard.framework.*;

/** Portable 3.0.5 comparison vector. Command 8001000008 returns eight diagnostic bytes. */
public class TransactionVector extends Applet {
    private final byte[] bytes = new byte[4];
    private byte[] created;

    public static void install(byte[] b, short off, byte len) {
        new TransactionVector().register();
    }

    @Override public void process(APDU a) {
        if (selectingApplet()) {
            return;
        }
        byte[] b = a.getBuffer();
        JCSystem.beginTransaction();
        short before = JCSystem.getUnusedCommitCapacity();
        created = new byte[12];
        created[0] = 7;
        Util.setShort(bytes, (short) 0, (short) 0x1122);
        Util.arrayCopy(bytes, (short) 0, bytes, (short) 1, (short) 2);
        Util.arrayFillNonAtomic(bytes, (short) 2, (short) 2, (byte) 9);
        short used = (short) (before - JCSystem.getUnusedCommitCapacity());
        JCSystem.abortTransaction();
        b[0] = created == null ? 0 : created[0];
        Util.arrayCopyNonAtomic(bytes, (short) 0, b, (short) 1, (short) 4);
        Util.setShort(b, (short) 5, used);
        b[7] = JCSystem.getTransactionDepth();
        a.setOutgoingAndSend((short) 0, (short) 8);
    }
}
