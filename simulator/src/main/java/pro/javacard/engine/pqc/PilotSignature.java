// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.pqc;

import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import javacardx.security.pqc.*;
import org.bouncycastle.crypto.signers.MLDSASigner;

import java.util.Arrays;
import com.licel.jcardsim.base.ArrayViews;
import javacard.framework.JCSystem;
import org.bouncycastle.crypto.params.ParametersWithContext;
import org.bouncycastle.crypto.params.ParametersWithRandom;
import java.util.ArrayList;

import static javacard.security.CryptoException.*;

public final class PilotSignature extends Signature {
    private final byte cipher;
    private PilotKey key;
    private byte mode;
    private byte[] context = new byte[0];
    private final ArrayList<byte[]> chunks = new ArrayList<>();
    private final byte[] live = JCSystem.makeTransientByteArray((short) 1, JCSystem.CLEAR_ON_RESET);

    private void discard() {
        for (byte[] chunk : chunks) {
            Arrays.fill(chunk, (byte) 0);
        }
        chunks.clear();
    }

    private static byte[] copy(byte[] input, short off, short length) {
        var src = ArrayViews.read(input, off, length);
        return Arrays.copyOfRange(src.storage(), src.start(), src.start() + length);
    }

    public PilotSignature(byte cipher) {
        this.cipher = cipher;
    }

    @Override
    public void init(Key candidate, byte mode) {
        discard();
        Arrays.fill(context, (byte) 0);
        context = new byte[0];
        live[0] = 1;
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
        key.checkInitialized();
        ArrayViews.read(input, off, length);
        if (live[0] == 0) {
            discard();
            live[0] = 1;
        }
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
            var randomized = new ParametersWithRandom(params, ((Simulator) Simulator.current()).rng());
            signer.init(true, new ParametersWithContext(randomized, context));
            if (externalMu()) {
                return PilotKey.export(signer.generateMuSignature(copy(input, off, length)), out, dest);
            }
            feed(signer, input, off, length);
            return PilotKey.export(signer.generateSignature(), out, dest);
        } catch (org.bouncycastle.crypto.CryptoException e) {
            throwIt(ILLEGAL_USE);
            return 0;
        } finally {
            discard();
            params.destroy();
        }
    }

    @Override
    public boolean verify(byte[] input, short off, short length, byte[] sig, short pos, short size) {
        check(MODE_VERIFY, input, off, length);
        try {
            ArrayViews.read(sig, pos, size);
            if (size != getLength()) {
                return false;
            }
            var signer = new MLDSASigner();
            signer.init(false, new ParametersWithContext(key.verificationKey(), context));
            var signature = copy(sig, pos, size);
            if (externalMu()) {
                return signer.verifyMuSignature(copy(input, off, length), signature);
            }
            feed(signer, input, off, length);
            return signer.verifySignature(signature);
        } finally {
            discard();
        }
    }

    private void feed(MLDSASigner signer, byte[] input, short off, short length) {
        for (byte[] chunk : chunks) {
            signer.update(chunk, 0, chunk.length);
        }
        var src = ArrayViews.read(input, off, length);
        signer.update(src.storage(), src.start(), length);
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
        return key.suite.signatureBytes;
    }

    @Override
    public void init(Key key, byte mode, byte[] params, short off, short len) {
        if (externalMu()) {
            throwIt(ILLEGAL_USE);
        }
        if (len < 0 || len > 255) {
            throwIt(ILLEGAL_VALUE);
        }
        init(key, mode);
        context = copy(params, off, len);
    }

    @Override
    public void update(byte[] input, short off, short len) {
        if (externalMu()) {
            throwIt(ILLEGAL_USE);
        }
        check(mode, input, off, len);
        if (len > 0) {
            chunks.add(copy(input, off, len));
        }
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
