// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package reference;

import javacard.framework.*;
import javacard.security.*;
import javacardx.crypto.Cipher;
import javacardx.crypto.kem.KEM;
import javacardx.security.pqc.*;

public final class Probe extends Applet {
    private final byte[] work = new byte[4627];
    private final byte[] input = new byte[1568];
    private final byte[] secret = JCSystem.makeTransientByteArray((short) 32, JCSystem.CLEAR_ON_DESELECT);
    private final PublicKey kemPub = (PublicKey) PQCKeyFactory.buildKey(NamedParameterSpec.ML_KEM_768, KeyBuilder.ATTR_PUBLIC);
    private final PrivateKey kemPriv = (PrivateKey) PQCKeyFactory.buildKey(NamedParameterSpec.ML_KEM_768, KeyBuilder.ATTR_PRIVATE);
    private final PublicKey dsaPub = (PublicKey) PQCKeyFactory.buildKey(NamedParameterSpec.ML_DSA_65, KeyBuilder.ATTR_PUBLIC);
    private final PrivateKey dsaPriv = (PrivateKey) PQCKeyFactory.buildKey(NamedParameterSpec.ML_DSA_65, KeyBuilder.ATTR_PRIVATE);
    private final MessageDigest digest = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
    private final Signature signature = Signature.getInstance(MessageDigest.ALG_NULL, Signature.SIG_CIPHER_ML_DSA, Cipher.PAD_NULL, false);
    private final KEM.Decapsulator kem = (KEM.Decapsulator) KEM.getInstance(KEM.ALG_ML_KEM,
            NamedParameterSpec.getInstance(NamedParameterSpec.ML_KEM_768), KEM.MODE_DECAPSULATION);
    private final PrivateKey seed = (PrivateKey) PQCKeyFactory.buildKey(NamedParameterSpec.ML_KEM_768,
            (short) (KeyBuilder.ATTR_PRIVATE | PQCKeyFactory.ATTR_SEED));
    private short size;
    private short used;

    public static void install(byte[] b, short off, byte len) {
        new Probe().register();
    }

    public void process(APDU a) {
        if (selectingApplet()) return;
        byte[] b = a.getBuffer();
        byte ins = b[1];
        short pos = Util.getShort(b, (short) 2);
        if (ins == 1) {
            if (pos < 0 || pos >= size) ISOException.throwIt(ISO7816.SW_WRONG_P1P2);
            short n = (short) (size - pos);
            if (n > 200) n = 200;
            a.setOutgoing();
            a.setOutgoingLength(n);
            a.sendBytesLong(work, pos, n);
            return;
        }
        if (ins == 2) {
            if (pos == 0) used = 0;
            short n = a.setIncomingAndReceive();
            if (pos != used || a.getIncomingLength() > (short) (input.length - used)) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
            while (n > 0) {
                used = Util.arrayCopyNonAtomic(b, a.getOffsetCdata(), input, used, n);
                n = a.receiveBytes(a.getOffsetCdata());
            }
            return;
        }
        size = 0;
        switch (ins) {
            case 9:
                KEM.Encapsulator sender = (KEM.Encapsulator) KEM.getInstance(KEM.ALG_ML_KEM,
                        NamedParameterSpec.getInstance(NamedParameterSpec.ML_KEM_768), KEM.MODE_ENCAPSULATION);
                try {
                    short n = sender.encapsulate(input, (short) 0, used, work, (short) 0, secret, (short) 0);
                    size = (short) (n + digest.doFinal(secret, (short) 0, (short) 32, work, n));
                } finally {
                    Util.arrayFillNonAtomic(secret, (short) 0, (short) secret.length, (byte) 0);
                }
                break;
            case 8:
                size = Util.setShort(work, (short) 0, kemPriv.getSize());
                size = Util.setShort(work, size, dsaPriv.getSize());
                size = Util.setShort(work, size, seed.getSize());
                break;
            case 3:
                PQCKeyFactory.generateKeyPair(kemPub, kemPriv);
                size = ((EncodableKey) kemPub).getEncoded(work, (short) 0);
                break;
            case 4:
                if (used != kem.cipherTextSize()) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
                try {
                    short n = kem.decapsulate(kemPriv, input, (short) 0, secret, (short) 0);
                    size = digest.doFinal(secret, (short) 0, n, work, (short) 0);
                } finally {
                    Util.arrayFillNonAtomic(secret, (short) 0, (short) secret.length, (byte) 0);
                }
                break;
            case 5:
                PQCKeyFactory.generateKeyPair(dsaPub, dsaPriv);
                size = ((EncodableKey) dsaPub).getEncoded(work, (short) 0);
                break;
            case 6:
                signature.init(dsaPriv, Signature.MODE_SIGN);
                size = signature.sign(input, (short) 0, used, work, (short) 0);
                break;
            case 7:
                try {
                    ((EncodableKey) seed).setEncoded(input, (short) 0, used);
                    PQCKeyFactory.generateKeyPair(seed, kemPub, kemPriv);
                    size = ((EncodableKey) kemPub).getEncoded(work, (short) 0);
                } finally {
                    seed.clearKey();
                    Util.arrayFillNonAtomic(input, (short) 0, used, (byte) 0);
                }
                break;
            default:
                ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
        }
        used = 0;
    }
}
