// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.derivation;

import javacard.security.*;
import pro.javacard.engine.core.CardDerivation;

public abstract class DerivationFunction {
    public static final short ALG_KDF_COUNTER_MODE = 1, ALG_KDF_DPI_MODE = 2, ALG_KDF_FEEDBACK_MODE = 3;
    public static final short ALG_PRF_TLS11 = 4, ALG_PRF_TLS12 = 5, ALG_KDF_IEEE_1363 = 6;
    public static final short ALG_KDF_ICAO_MRTD = 7, ALG_KDF_ANSI_X9_63 = 8, ALG_KDF_HKDF = 9;
    public static final short ALG_HKDF_EXPAND_LABEL_TLS13 = 10;

    protected DerivationFunction() {}

    public static DerivationFunction getInstance(short algorithm, boolean externalAccess) throws CryptoException {
        return new CardDerivation(algorithm);
    }

    public abstract void init(AlgorithmParameterSpec params) throws CryptoException;
    public abstract short getAlgorithm();
    public abstract short nextBytes(byte[] dest, short offset, short length) throws CryptoException;
    public abstract short nextBytes(SecretKey key) throws CryptoException;
    public abstract short lastBytes(byte[] dest, short offset, short length) throws CryptoException;
    public abstract short lastBytes(SecretKey key) throws CryptoException;

    public static final class OneShot extends DerivationFunction {
        private final CardDerivation state;

        private OneShot(byte algorithm) {
            state = new CardDerivation(algorithm);
        }

        public static final OneShot open(byte algorithm) throws CryptoException {
            return new OneShot(algorithm);
        }

        public void close() {
            state.release();
        }

        @Override
        public void init(AlgorithmParameterSpec params) throws CryptoException {
            state.init(params);
        }

        @Override
        public short getAlgorithm() {
            return state.getAlgorithm();
        }

        @Override
        public short nextBytes(byte[] out, short offset, short length) throws CryptoException {
            return state.nextBytes(out, offset, length);
        }

        @Override
        public short nextBytes(SecretKey key) throws CryptoException {
            return state.nextBytes(key);
        }

        @Override
        public short lastBytes(byte[] out, short offset, short length) throws CryptoException {
            return state.lastBytes(out, offset, length);
        }

        @Override
        public short lastBytes(SecretKey key) throws CryptoException {
            return state.lastBytes(key);
        }
    }
}
