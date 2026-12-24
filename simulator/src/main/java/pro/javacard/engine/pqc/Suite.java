// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.pqc;

import javacard.security.CryptoException;
import org.bouncycastle.crypto.params.MLDSAParameters;
import org.bouncycastle.crypto.params.MLKEMParameters;

import static javacard.security.NamedParameterSpec.*;

public enum Suite {
    K512(512, 800, 1632, MLKEMParameters.ml_kem_512),
    K768(768, 1184, 2400, MLKEMParameters.ml_kem_768),
    K1024(1024, 1568, 3168, MLKEMParameters.ml_kem_1024),
    D44(44, 1312, 2560, 2420, MLDSAParameters.ml_dsa_44),
    D65(65, 1952, 4032, 3309, MLDSAParameters.ml_dsa_65),
    D87(87, 2592, 4896, 4627, MLDSAParameters.ml_dsa_87);

    final short size, publicBytes, privateBytes, signatureBytes;
    final MLKEMParameters kem;
    final MLDSAParameters dsa;

    Suite(int size, int pub, int priv, MLKEMParameters kem) {
        this(size, pub, priv, 0, null, kem);
    }

    Suite(int size, int pub, int priv, int signature, MLDSAParameters dsa) {
        this(size, pub, priv, signature, dsa, null);
    }

    Suite(int size, int pub, int priv, int signature, MLDSAParameters dsa, MLKEMParameters kem) {
        this.size = (short) size;
        publicBytes = (short) pub;
        privateBytes = (short) priv;
        signatureBytes = (short) signature;
        this.dsa = dsa;
        this.kem = kem;
    }

    public static Suite of(short name) {
        return switch (name) {
            case ML_KEM_512 -> K512;
            case ML_KEM_768 -> K768;
            case ML_KEM_1024 -> K1024;
            case ML_DSA_44 -> D44;
            case ML_DSA_65 -> D65;
            case ML_DSA_87 -> D87;
            default -> throw new CryptoException(CryptoException.NO_SUCH_ALGORITHM);
        };
    }
}
