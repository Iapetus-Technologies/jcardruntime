// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.crypto;

import com.licel.jcardsim.base.ArrayViews;
import javacard.security.*;
import pro.javacard.engine.pqc.KemService;

import java.math.BigInteger;
import java.security.AlgorithmParameters;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.spec.*;
import java.util.Arrays;

import static javacard.security.CryptoException.*;
import static javacard.security.NamedParameterSpec.*;

// Use the public Java 21 KEM API when present. Keep Java 17 builds loadable.
public final class DhKem extends KemService {
    private final short name;
    private final int bits;
    private final short encodedSize;
    private final Object kem;
    private final ECParameterSpec ec;
    private final java.security.spec.NamedParameterSpec xec;

    public static DhKem create(short name) {
        return switch (name) {
            case SECP256R1 -> new DhKem(name, 256, 65, 32);
            case SECP384R1 -> new DhKem(name, 384, 97, 48);
            case SECP521R1 -> new DhKem(name, 521, 133, 64);
            case X25519 -> new DhKem(name, 255, 32, 32);
            case X448 -> new DhKem(name, 448, 56, 64);
            default -> throw new CryptoException(NO_SUCH_ALGORITHM);
        };
    }

    private DhKem(short name, int bits, int length, int secret) {
        super((short) secret, (short) length);
        this.name = name;
        this.bits = bits;
        encodedSize = (short) length;
        try {
            kem = Class.forName("javax.crypto.KEM").getMethod("getInstance", String.class).invoke(null, "DHKEM");
            if (name == X25519 || name == X448) {
                xec = new java.security.spec.NamedParameterSpec(name == X25519 ? "X25519" : "X448");
                ec = null;
            } else {
                var params = AlgorithmParameters.getInstance("EC");
                params.init(new ECGenParameterSpec("secp" + bits + "r1"));
                ec = params.getParameterSpec(ECParameterSpec.class);
                xec = null;
            }
        } catch (ReflectiveOperationException | GeneralSecurityException e) {
            throw new CryptoException(NO_SUCH_ALGORITHM);
        }
    }

    @Override
    public short cipherTextSize() {
        return encodedSize;
    }

    private void check(Key key) {
        if (!key.isInitialized()) {
            throwIt(UNINITIALIZED_KEY);
        }
        if (xec != null) {
            if (!(key instanceof XECKey curve) || curve.getParams().getName() != name) {
                throwIt(ILLEGAL_VALUE);
            }
        } else if (!(key instanceof ECKeyImpl curve) || key.getSize() != bits
                || !curve.getDomainParameters().equals(ECDomain.getDefaultsDomainParameters(key.getType(), key.getSize()))) {
            throwIt(ILLEGAL_VALUE);
        }
    }

    @Override
    public byte[] read(PublicKey key) {
        check(key);
        byte[] bytes = new byte[encodedSize];
        if (xec != null) {
            ((XECPublicKey) key).getEncoded(bytes, (short) 0);
        } else if (((ECPublicKey) key).getW(bytes, (short) 0) != encodedSize) {
            throwIt(ILLEGAL_VALUE);
        }
        return bytes;
    }

    private java.security.PublicKey decode(byte[] bytes) throws GeneralSecurityException {
        if (xec != null) {
            var u = new BigInteger(1, org.bouncycastle.util.Arrays.reverse(bytes));
            return KeyFactory.getInstance("XDH").generatePublic(new XECPublicKeySpec(xec, u));
        }
        if (bytes[0] != 4) {
            throwIt(ILLEGAL_VALUE);
        }
        int n = (bits + 7) / 8;
        var point = new ECPoint(new BigInteger(1, bytes, 1, n), new BigInteger(1, bytes, 1 + n, n));
        return KeyFactory.getInstance("EC").generatePublic(new ECPublicKeySpec(point, ec));
    }

    private java.security.PrivateKey decode(PrivateKey key) throws GeneralSecurityException {
        check(key);
        byte[] bytes = new byte[(bits + 7) / 8];
        try {
            if (xec != null) {
                ((XECPrivateKey) key).getEncoded(bytes, (short) 0);
                return KeyFactory.getInstance("XDH").generatePrivate(new XECPrivateKeySpec(xec, bytes));
            }
            int n = ((ECPrivateKey) key).getS(bytes, (short) 0);
            var scalar = new BigInteger(1, bytes, 0, n);
            return KeyFactory.getInstance("EC").generatePrivate(new ECPrivateKeySpec(scalar, ec));
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    @Override
    public short send(byte[] encoded, byte[] ct, short pos, Output output) {
        var dest = ArrayViews.write(ct, pos, encodedSize, true);
        try {
            var sender = kem.getClass().getMethod("newEncapsulator", java.security.PublicKey.class).invoke(kem, decode(encoded));
            var pair = sender.getClass().getMethod("encapsulate").invoke(sender);
            var secret = (javax.crypto.SecretKey) pair.getClass().getMethod("key").invoke(pair);
            var ciphertext = (byte[]) pair.getClass().getMethod("encapsulation").invoke(pair);
            deliver(secret.getEncoded(), output);
            System.arraycopy(ciphertext, 0, dest.storage(), dest.start(), encodedSize);
            return encodedSize;
        } catch (ReflectiveOperationException | GeneralSecurityException e) {
            throw new CryptoException(ILLEGAL_VALUE);
        }
    }

    @Override
    public short receive(PrivateKey key, byte[] ct, short pos, Output output) {
        byte[] ciphertext = read(ct, pos, encodedSize);
        try {
            var receiver = kem.getClass().getMethod("newDecapsulator", java.security.PrivateKey.class).invoke(kem, decode(key));
            var secret = (javax.crypto.SecretKey) receiver.getClass().getMethod("decapsulate", byte[].class)
                    .invoke(receiver, ciphertext);
            return deliver(secret.getEncoded(), output);
        } catch (ReflectiveOperationException | GeneralSecurityException e) {
            throw new CryptoException(ILLEGAL_VALUE);
        }
    }
}
