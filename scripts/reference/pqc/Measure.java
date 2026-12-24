// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package reference;

import javacard.framework.*;
import javacard.security.*;
import javacardx.crypto.kem.KEM;
import javacardx.security.pqc.PQCKeyFactory;

/** Disposable fixture. INS 1 prepares one key pair, INS 2 runs one private operation. */
public final class Measure extends Applet {
    private final byte[] work = JCSystem.makeTransientByteArray((short) 4700, JCSystem.CLEAR_ON_RESET);
    private PrivateKey key;
    private KEM.Decapsulator receiver;
    private Signature signer;

    public static void install(byte[] b, short off, byte len) {
        new Measure().register();
    }

    public void process(APDU apdu) {
        if (selectingApplet()) return;
        byte[] b = apdu.getBuffer();
        short zero = 0;
        if (b[1] == 1) {
            short name = Util.getShort(b, (short) 2);
            apdu.setIncomingAndReceive();
            boolean seed = b[apdu.getOffsetCdata()] != 0;
            short attributes = (short) (KeyBuilder.ATTR_PRIVATE | (seed ? PQCKeyFactory.ATTR_SEED : 0));
            key = (PrivateKey) PQCKeyFactory.buildKey(name, attributes);
            PublicKey pub = (PublicKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PUBLIC);
            PQCKeyFactory.generateKeyPair(pub, key);
            if (name <= NamedParameterSpec.ML_KEM_1024) {
                short mode = (short) (3 | (seed ? KEM.MODE_EXPAND : 0));
                KEM kem = KEM.getInstance(KEM.ALG_ML_KEM, NamedParameterSpec.getInstance(name), mode);
                receiver = (KEM.Decapsulator) kem;
                ((KEM.Encapsulator) kem).encapsulate(pub, work, zero, work, (short) 2000);
                Util.arrayFillNonAtomic(work, (short) 2000, (short) 32, (byte) 0);
            } else {
                signer = Signature.getInstance((byte) 0, seed ? Signature.SIG_CIPHER_ML_DSA_EXPAND_SEED
                        : Signature.SIG_CIPHER_ML_DSA, (byte) 0, false);
                signer.init(key, Signature.MODE_SIGN);
            }
        } else if (b[1] == 2) {
            if (receiver != null) {
                receiver.decapsulate(key, work, zero, work, (short) 2000);
                Util.arrayFillNonAtomic(work, (short) 2000, (short) 32, (byte) 0);
            } else {
                signer.sign(work, zero, (short) 64, work, (short) 64);
            }
        } else {
            key.clearKey();
        }
    }
}
