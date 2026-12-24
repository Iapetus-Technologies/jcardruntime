// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import com.licel.jcardsim.base.ArrayViews;
import javacard.security.*;
import org.bouncycastle.crypto.Signer;
import org.bouncycastle.crypto.signers.*;
import java.util.Arrays;

import static javacard.security.CryptoException.*;

public final class EdSignature extends Signature {
    private final byte cipher;
    private Signer signer;
    private CurveKey key;
    private byte mode;

    public EdSignature(byte cipher) {
        this.cipher = cipher;
    }

    @Override
    public void init(Key candidate, byte mode) {
        init(candidate, mode, new byte[0], (short) 0, (short) 0);
    }

    @Override
    public void init(Key candidate, byte mode, byte[] params, short offset, short length) {
        signer = null;
        key = null;
        if (!(candidate instanceof CurveKey)
                || !(mode == MODE_SIGN && candidate instanceof XECPrivateKey
                || mode == MODE_VERIFY && candidate instanceof XECPublicKey) || length > 255) {
            throwIt(ILLEGAL_VALUE);
        }
        var curve = (CurveKey) candidate;
        curve.check();
        short id = curve.getParams().getName();
        boolean small = id == NamedParameterSpec.ED25519;
        if (!small && id != NamedParameterSpec.ED448 || cipher >= 15 && ((cipher & 1) == 1) != small) {
            throwIt(ILLEGAL_VALUE);
        }
        boolean prehash = cipher == 14 || cipher >= 17;
        var input = ArrayViews.read(params, offset, length);
        byte[] context = Arrays.copyOfRange(input.storage(), input.start(), input.start() + length);
        if (small && !prehash && length != 0) {
            throwIt(ILLEGAL_VALUE);
        }
        Signer engine;
        if (small) {
            engine = prehash ? new Ed25519phSigner(context) : new Ed25519Signer();
        } else {
            engine = prehash ? new Ed448phSigner(context) : new Ed448Signer(context);
        }
        engine.init(mode == MODE_SIGN, curve.parameters());
        this.mode = mode;
        key = curve;
        signer = engine;
    }

    @Override
    public byte getAlgorithm() {
        return 0;
    }

    @Override
    public byte getMessageDigestAlgorithm() {
        return 0;
    }

    @Override
    public byte getCipherAlgorithm() {
        return cipher;
    }

    @Override
    public byte getPaddingAlgorithm() {
        return 0;
    }

    @Override
    public short getLength() {
        if (signer == null) {
            throwIt(INVALID_INIT);
        }
        key.check();
        return (short) (key.getEncodingLength() * 2);
    }

    @Override
    public void update(byte[] input, short offset, short length) {
        getLength();
        var src = ArrayViews.read(input, offset, length);
        signer.update(src.storage(), src.start(), length);
    }

    @Override
    public short sign(byte[] input, short offset, short length, byte[] output, short dest) {
        if (mode != MODE_SIGN) {
            throwIt(INVALID_INIT);
        }
        var result = ArrayViews.write(output, dest, getLength(), false);
        update(input, offset, length);
        try {
            byte[] signature = signer.generateSignature();
            System.arraycopy(signature, 0, result.storage(), result.start(), signature.length);
            return (short) signature.length;
        } catch (org.bouncycastle.crypto.CryptoException e) {
            throw new CryptoException(ILLEGAL_USE);
        }
    }

    @Override
    public boolean verify(byte[] input, short offset, short length, byte[] sig, short pos, short size) {
        if (mode != MODE_VERIFY) {
            throwIt(INVALID_INIT);
        }
        var src = ArrayViews.read(sig, pos, size);
        update(input, offset, length);
        return signer.verifySignature(Arrays.copyOfRange(src.storage(), src.start(), src.start() + size));
    }

    @Override
    public void setInitialDigest(byte[] digest, short off, short len, byte[] count, short pos, short size) {
        throwIt(ILLEGAL_USE);
    }

    @Override
    public short signPreComputedHash(byte[] in, short off, short len, byte[] out, short dest) {
        throw new CryptoException(ILLEGAL_USE);
    }

    @Override
    public boolean verifyPreComputedHash(byte[] in, short off, short len, byte[] sig, short pos, short size) {
        throw new CryptoException(ILLEGAL_USE);
    }
}
