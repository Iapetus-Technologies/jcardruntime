// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package reference;

import javacard.framework.*;
import javacard.security.*;
import javacardx.apdu.ExtendedLength;
import javacardx.crypto.kem.KEM;
import javacardx.security.pqc.*;

public final class Probe extends Applet implements ExtendedLength {
    private final byte[] data = JCSystem.makeTransientByteArray((short) 18000, JCSystem.CLEAR_ON_DESELECT);
    private final MessageDigest digest = MessageDigest.getInstance(MessageDigest.ALG_SHA_256, false);
    private PrivateKey privateKey;
    private KEM kem;

    public static void install(byte[] b, short off, byte len) {
        new Probe().register();
    }

    public void process(APDU apdu) {
        if (selectingApplet()) return;
        byte[] b = apdu.getBuffer();
        short name = Util.getShort(b, (short) 2);
        short size = 0;
        short n = apdu.setIncomingAndReceive();
        while (n > 0) {
            size = Util.arrayCopyNonAtomic(b, apdu.getOffsetCdata(), data, size, n);
            n = apdu.receiveBytes(apdu.getOffsetCdata());
        }
        if (size != apdu.getIncomingLength()) ISOException.throwIt(ISO7816.SW_WRONG_LENGTH);
        switch (b[1]) {
            case 1:
            case 2:
                verify(name, b[1] == 2, size);
                return;
            case 3:
                n = setup(name, Util.getShort(data, (short) 0), b);
                break;
            case 4:
                n = ((KEM.Decapsulator) kem).decapsulate(privateKey, data, (short) 0, data, size);
                privateKey.clearKey();
                n = confirm(size, n, b, (short) 0);
                break;
            case 5:
                KEM.Encapsulator sender = (KEM.Encapsulator) kem;
                short length = sender.encapsulate(data, (short) 0, size, b, (short) 0, data, size);
                n = (short) (length + confirm(size, sender.sharedSecretSize(), b, length));
                break;
            case 6:
                checkBoundaries();
                return;
            default:
                ISOException.throwIt(ISO7816.SW_INS_NOT_SUPPORTED);
                return;
        }
        apdu.setOutgoingAndSend((short) 0, n);
    }

    private void checkBoundaries() {
        short name = NamedParameterSpec.ML_KEM_512;
        short zero = 0;
        EncodableKey pub = (EncodableKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PUBLIC);
        PrivateKey priv = (PrivateKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PRIVATE);
        PQCKeyFactory.generateKeyPair((PublicKey) pub, priv);
        short len = pub.getEncodingLength();
        try {
            pub.getEncoded(data, (short) -1);
            ISOException.throwIt((short) 0x6F01);
        } catch (ArrayIndexOutOfBoundsException expected) {}
        try {
            pub.setEncoded(data, (short) (data.length - len + 1), len);
            ISOException.throwIt((short) 0x6F02);
        } catch (ArrayIndexOutOfBoundsException expected) {}
        KEM.Encapsulator sender = (KEM.Encapsulator) KEM.getInstance(KEM.ALG_ML_KEM,
                NamedParameterSpec.getInstance(name), KEM.MODE_ENCAPSULATION);
        try {
            sender.encapsulate((PublicKey) pub, data, zero, data, (short) (data.length - 31));
            ISOException.throwIt((short) 0x6F03);
        } catch (ArrayIndexOutOfBoundsException expected) {}
        try {
            Signature sig = Signature.getInstance((byte) 0, Signature.SIG_CIPHER_ML_DSA, (byte) 0, false);
            sig.init(priv, Signature.MODE_SIGN);
            ISOException.throwIt((short) 0x6F04);
        } catch (CryptoException expected) {
            if (expected.getReason() != CryptoException.ILLEGAL_VALUE) throw expected;
        }
        priv.clearKey();
        pub.clearKey();
        try {
            sender.encapsulate((PublicKey) pub, data, zero, data, (short) 1000);
            ISOException.throwIt((short) 0x6F05);
        } catch (CryptoException expected) {
            if (expected.getReason() != CryptoException.UNINITIALIZED_KEY) throw expected;
        }
    }

    private short confirm(short off, short len, byte[] b, short dest) {
        try {
            return digest.doFinal(data, off, len, b, dest);
        } finally {
            Util.arrayFillNonAtomic(data, off, len, (byte) 0);
        }
    }

    private short setup(short name, short bits, byte[] b) {
        NamedParameterSpec spec = NamedParameterSpec.getInstance(name);
        kem = KEM.getInstance(KEM.ALG_DHKEM, spec, (short) 3);
        KeyPair pair = bits == 0 ? new KeyPair(
                (PublicKey) KeyBuilder.buildXECKey(spec, KeyBuilder.ATTR_PUBLIC, false),
                (PrivateKey) KeyBuilder.buildXECKey(spec, KeyBuilder.ATTR_PRIVATE, false))
                : new KeyPair(KeyPair.ALG_EC_FP, bits);
        pair.genKeyPair();
        privateKey = pair.getPrivate();
        return bits == 0 ? ((XECKey) pair.getPublic()).getEncoded(b, (short) 0)
                : ((ECPublicKey) pair.getPublic()).getW(b, (short) 0);
    }

    private void verify(short name, boolean external, short size) {
        EncodableKey pub = (EncodableKey) PQCKeyFactory.buildKey(name, KeyBuilder.ATTR_PUBLIC);
        short start = pub.getEncodingLength();
        pub.setEncoded(data, (short) 0, start);
        short context = (short) (data[start++] & 255);
        Signature sig = Signature.getInstance((byte) 0, external ? Signature.SIG_CIPHER_ML_DSA_EXTERNAL_MU
                : Signature.SIG_CIPHER_ML_DSA, (byte) 0, false);
        if (external) sig.init(pub, Signature.MODE_VERIFY);
        else sig.init(pub, Signature.MODE_VERIFY, data, start, context);
        start += context;
        short pos = (short) (size - sig.getLength());
        if (!sig.verify(data, start, (short) (pos - start), data, pos, sig.getLength())) {
            ISOException.throwIt((short) 0x6988);
        }
    }
}
