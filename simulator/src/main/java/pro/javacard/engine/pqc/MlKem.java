// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.pqc;

import com.licel.jcardsim.base.ArrayViews;
import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import org.bouncycastle.crypto.kems.MLKEMExtractor;
import org.bouncycastle.crypto.kems.MLKEMGenerator;
import org.bouncycastle.crypto.params.MLKEMPublicKeyParameters;

import java.util.Arrays;
import java.util.Objects;
import javax.security.auth.DestroyFailedException;

import static javacard.security.CryptoException.*;

final class MlKem extends KemService {
    private final Suite suite;
    private final boolean expand;

    MlKem(short name, boolean expand) {
        super((short) 32, Suite.of(name).publicBytes);
        suite = Suite.of(name);
        if (suite.kem == null) {
            throwIt(NO_SUCH_ALGORITHM);
        }
        this.expand = expand;
    }

    @Override
    public short cipherTextSize() {
        return (short) suite.kem.getEncapsulationLength();
    }

    private PilotKey requireKey(Key key) {
        if (!(Objects.requireNonNull(key) instanceof PilotKey k) || k.suite != suite) {
            throw new CryptoException(ILLEGAL_VALUE);
        }
        k.checkInitialized();
        return k;
    }

    @Override
    public byte[] read(PublicKey key) {
        byte[] encoded = new byte[suite.publicBytes];
        requireKey(key).getEncoded(encoded, (short) 0);
        return encoded;
    }

    @Override
    public short send(byte[] encoded, byte[] ct, short pos, Output output) {
        var dest = ArrayViews.write(ct, pos, cipherTextSize(), true);
        MLKEMPublicKeyParameters key;
        try {
            key = new MLKEMPublicKeyParameters(suite.kem, encoded);
        } catch (IllegalArgumentException e) {
            throw new CryptoException(ILLEGAL_VALUE);
        }
        var pair = new MLKEMGenerator(((Simulator) Simulator.current()).rng()).generateEncapsulated(key);
        try {
            byte[] ciphertext = pair.getEncapsulation();
            deliver(pair.getSecret(), output);
            System.arraycopy(ciphertext, 0, dest.storage(), dest.start(), ciphertext.length);
            return (short) ciphertext.length;
        } finally {
            try {
                pair.destroy();
            } catch (DestroyFailedException e) {
                throw new CryptoException(ILLEGAL_USE);
            }
        }
    }

    @Override
    public short receive(PrivateKey key, byte[] ct, short pos, Output output) {
        var k = requireKey(key);
        if (k.seed && !expand) {
            throwIt(ILLEGAL_VALUE);
        }
        var src = ArrayViews.read(ct, pos, cipherTextSize());
        byte[] ciphertext = Arrays.copyOfRange(src.storage(), src.start(), src.start() + cipherTextSize());
        var params = k.kem();
        try {
            return deliver(new MLKEMExtractor(params).extractSecret(ciphertext), output);
        } finally {
            params.destroy();
        }
    }

}
