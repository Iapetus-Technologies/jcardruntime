// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.crypto.kem;

import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import pro.javacard.engine.Preview;
import pro.javacard.engine.pqc.PilotKey;

public abstract class KEM {
    public static final short ALG_DHKEM = 1, ALG_ML_KEM = 2;
    public static final short MODE_ENCAPSULATION = 1, MODE_DECAPSULATION = 2, MODE_EXPAND = 4096;

    private KEM() {}

    public interface Encapsulator {
        short encapsulate(byte[] key, short off, short len, byte[] ct, short pos, byte[] out, short dest) throws CryptoException;
        short encapsulate(byte[] key, short off, short len, byte[] ct, short pos, SecretKey out, short dest, short size) throws CryptoException;
        short encapsulate(PublicKey key, byte[] ct, short pos, byte[] out, short dest) throws CryptoException;
        short encapsulate(PublicKey key, byte[] ct, short pos, SecretKey out, short dest, short size) throws CryptoException;
        short sharedSecretSize();
        short cipherTextSize();
    }

    public interface Decapsulator {
        short decapsulate(PrivateKey key, byte[] ct, short pos, byte[] out, short dest) throws CryptoException;
        short decapsulate(PrivateKey key, byte[] ct, short pos, SecretKey out, short dest, short size) throws CryptoException;
        short sharedSecretSize();
        short cipherTextSize();
    }

    public static KEM getInstance(short algorithm, AlgorithmParameterSpec params, short mode) {
        if (Simulator.currentPreview() != Preview.ALL || algorithm != ALG_ML_KEM
                || !(params instanceof NamedParameterSpec named) || named.getName() != NamedParameterSpec.ML_KEM_768
                || (mode & ~MODE_EXPAND) != MODE_DECAPSULATION) {
            CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
        }
        return new Receiver((mode & MODE_EXPAND) != 0);
    }

    private static final class Receiver extends KEM implements Decapsulator {
        private final boolean expand;

        Receiver(boolean expand) {
            this.expand = expand;
        }

        @Override
        public short decapsulate(PrivateKey key, byte[] ct, short pos, byte[] out, short dest) {
            return PilotKey.decapsulate(key, expand, ct, pos, out, dest);
        }

        @Override
        public short decapsulate(PrivateKey key, byte[] ct, short pos, SecretKey out, short dest, short size) {
            CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
            return 0;
        }

        @Override
        public short sharedSecretSize() {
            return 32;
        }

        @Override
        public short cipherTextSize() {
            return 1088;
        }
    }
}
