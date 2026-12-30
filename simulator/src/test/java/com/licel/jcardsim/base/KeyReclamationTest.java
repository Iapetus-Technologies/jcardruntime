// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import apdu4j.core.CommandAPDU;
import com.licel.jcardsim.utils.AIDUtil;
import javacard.framework.*;
import javacard.security.*;
import org.testng.annotations.Test;
import pro.javacard.engine.JavaCardEngine;

import static org.testng.Assert.*;

public class KeyReclamationTest {
    private static final AID AID = AIDUtil.create("010203040501");

    public static class Probe extends Applet {
        private AESKey aes;
        private KeyPair pair;
        private final byte[] saved = new byte[97];
        private final byte[] scratch = new byte[97];
        private short length;

        public static void install(byte[] data, short offset, byte size) {
            new Probe().register();
        }

        private short read(byte[] dest) {
            if (aes != null) {
                return aes.getKey(dest, (short) 0);
            }
            short end = ((ECPublicKey) pair.getPublic()).getW(dest, (short) 0);
            return (short) (end + ((ECPrivateKey) pair.getPrivate()).getS(dest, end));
        }

        @Override
        public void process(APDU apdu) {
            if (selectingApplet()) {
                return;
            }
            switch (apdu.getBuffer()[1]) {
                case 1, 2 -> {
                    byte type = apdu.getBuffer()[1] == 1 ? KeyBuilder.TYPE_AES : KeyBuilder.TYPE_AES_TRANSIENT_DESELECT;
                    aes = (AESKey) KeyBuilder.buildKey(type, KeyBuilder.LENGTH_AES_256, false);
                    scratch[0] = 42;
                    aes.setKey(scratch, (short) 0);
                    length = read(saved);
                    JCSystem.requestObjectDeletion();
                }
                case 3 -> {
                    JCSystem.requestObjectDeletion();
                    pair = new KeyPair(KeyPair.ALG_EC_FP, KeyBuilder.LENGTH_EC_FP_256);
                    pair.genKeyPair();
                    length = read(saved);
                }
                case 4 -> {
                    if (aes == null && (!pair.getPublic().isInitialized() || !pair.getPrivate().isInitialized())
                            || length == 0 || read(scratch) != length
                            || Util.arrayCompare(saved, (short) 0, scratch, (short) 0, length) != 0) {
                        ISOException.throwIt((short) 0x6984);
                    }
                }
                case 5 -> {
                    aes = null;
                    pair = null;
                    JCSystem.requestObjectDeletion();
                }
                case 6 -> {
                    if (aes.isInitialized()) {
                        ISOException.throwIt((short) 0x6985);
                    }
                }
                default -> ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
            }
        }
    }

    @Test public void persistentAes() {
        checkLifetime(1);
    }

    @Test public void transientAes() {
        checkLifetime(2);
    }

    @Test public void ecPairCreatedAfterRequest() {
        checkLifetime(3);
    }

    private void checkLifetime(int mode) {
        var card = (Simulator) JavaCardEngine.create();
        card.installApplet(AID, Probe.class);
        var memory = card.getTransientMemory();
        try (var session = card.connect()) {
            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
            int baseline = memory.getSumPersistent();
            int deselect = memory.getSumCOD();
            assertEquals(session.transmit(new CommandAPDU(0x80, mode, 0, 0)).getSW(), 0x9000);
            assertEquals(session.transmit(new CommandAPDU(0x80, 4, 0, 0)).getSW(), 0x9000, "after deletion request");
            assertEquals(session.transmit(AIDUtil.select(AID)).getSW(), 0x9000);
            assertEquals(session.transmit(new CommandAPDU(0x80, mode == 2 ? 6 : 4, 0, 0)).getSW(), 0x9000, "after reselect");
            assertEquals(session.transmit(new CommandAPDU(0x80, 5, 0, 0)).getSW(), 0x9000);
            assertEquals(memory.getSumPersistent(), baseline);
            assertEquals(memory.getSumCOD(), deselect);
        }
    }
}
