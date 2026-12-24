// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.pqc;

import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import javacardx.security.pqc.*;
import org.bouncycastle.crypto.signers.MLDSASigner;

import java.util.Arrays;
import java.util.Objects;

import static javacard.security.CryptoException.*;

public final class PilotSignature extends Signature {
    private final byte cipher;
    private PilotKey key;
    private byte mode;

    public PilotSignature(byte cipher) {
        this.cipher = cipher;
    }

    @Override
    public void init(Key candidate, byte mode) {
        key = null;
        if (!(candidate instanceof PilotKey)
                || !(mode == MODE_SIGN && candidate instanceof MLDSAPrivateKey
                || mode == MODE_VERIFY && candidate instanceof MLDSAPublicKey)
                || ((PilotKey) candidate).seed && cipher < 23) {
            throwIt(ILLEGAL_VALUE);
        }
        ((PilotKey) candidate).checkInitialized();
        key = (PilotKey) candidate;
        this.mode = mode;
    }

    private void check(byte expected, byte[] input, short off, short length) {
        if (key == null || mode != expected) {
            throwIt(INVALID_INIT);
        }
        Simulator.__checkArray(input);
        Objects.checkFromIndexSize(off, length, input.length);
        if (externalMu() && length != 64) {
            throwIt(ILLEGAL_VALUE);
        }
    }

    private boolean externalMu() {
        return cipher == 22 || cipher == 24;
    }

    @Override
    public short sign(byte[] input, short off, short length, byte[] out, short dest) {
        check(MODE_SIGN, input, off, length);
        var signer = new MLDSASigner();
        var params = key.signingKey();
        try {
            signer.init(true, params);
            if (externalMu()) {
                return PilotKey.export(signer.generateMuSignature(Arrays.copyOfRange(input, off, off + length)), out, dest);
            }
            signer.update(input, off, length);
            return PilotKey.export(signer.generateSignature(), out, dest);
        } catch (org.bouncycastle.crypto.CryptoException e) {
            throwIt(ILLEGAL_USE);
            return 0;
        } finally {
            params.destroy();
        }
    }

    @Override
    public boolean verify(byte[] input, short off, short length, byte[] sig, short pos, short size) {
        check(MODE_VERIFY, input, off, length);
        Simulator.__checkArray(sig);
        Objects.checkFromIndexSize(pos, size, sig.length);
        if (size != getLength()) {
            return false;
        }
        var signer = new MLDSASigner();
        signer.init(false, key.verificationKey());
        var signature = Arrays.copyOfRange(sig, pos, pos + size);
        if (externalMu()) {
            return signer.verifyMuSignature(Arrays.copyOfRange(input, off, off + length), signature);
        }
        signer.update(input, off, length);
        return signer.verifySignature(signature);
    }

    @Override
    public byte getAlgorithm() {
        return 0;
    }

    @Override
    public byte getCipherAlgorithm() {
        return cipher;
    }

    @Override
    public byte getMessageDigestAlgorithm() {
        return 0;
    }

    @Override
    public byte getPaddingAlgorithm() {
        return 0;
    }

    @Override
    public short getLength() {
        if (key == null) {
            throwIt(INVALID_INIT);
        }
        key.checkInitialized();
        return 3309;
    }

    @Override
    public void init(Key key, byte mode, byte[] params, short off, short len) {
        throwIt(ILLEGAL_VALUE);
    }

    @Override
    public void update(byte[] input, short off, short len) {
        throwIt(ILLEGAL_USE);
    }

    @Override
    public void setInitialDigest(byte[] digest, short off, short len, byte[] count, short pos, short size) {
        throwIt(ILLEGAL_USE);
    }

    @Override
    public short signPreComputedHash(byte[] in, short off, short len, byte[] out, short dest) {
        throwIt(ILLEGAL_USE);
        return 0;
    }

    @Override
    public boolean verifyPreComputedHash(byte[] in, short off, short len, byte[] sig, short pos, short size) {
        throwIt(ILLEGAL_USE);
        return false;
    }
}
