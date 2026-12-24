// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacard.security;

import com.licel.jcardsim.base.Simulator;
import pro.javacard.engine.Preview;

public class NamedParameterSpec implements AlgorithmParameterSpec {
    public static final short ED25519 = 257;
    public static final short ED448 = 514;
    public static final short X25519 = 259;
    public static final short X448 = 516;
    public static final short FRP256V1 = 1025;
    public static final short SM2 = 768;
    public static final short SECP192R1 = 4097;
    public static final short SECP224R1 = 4098;
    public static final short SECP256R1 = 4099;
    public static final short SECP384R1 = 4100;
    public static final short SECP521R1 = 4101;
    public static final short BRAINPOOLP192R1 = 8195;
    public static final short BRAINPOOLP192T1 = 8196;
    public static final short BRAINPOOLP224R1 = 8197;
    public static final short BRAINPOOLP224T1 = 8198;
    public static final short BRAINPOOLP256R1 = 8199;
    public static final short BRAINPOOLP256T1 = 8200;
    public static final short BRAINPOOLP320R1 = 8201;
    public static final short BRAINPOOLP320T1 = 8202;
    public static final short BRAINPOOLP384R1 = 8203;
    public static final short BRAINPOOLP384T1 = 8204;
    public static final short BRAINPOOLP512R1 = 8205;
    public static final short BRAINPOOLP512T1 = 8206;
    public static final short ML_KEM_512 = 1281, ML_KEM_768 = 1282, ML_KEM_1024 = 1283;
    public static final short ML_DSA_44 = 1793, ML_DSA_65 = 1794, ML_DSA_87 = 1795;
    private final short name;

    private NamedParameterSpec(short name) {
        this.name = name;
    }

    public static final NamedParameterSpec getInstance(short name) throws CryptoException {
        if (Simulator.currentVersion().versionWord() >= 0x0301
                && (name == X25519 || name == X448 || name == ED25519 || name == ED448
                || name == FRP256V1 || name == SM2 || name >= SECP192R1 && name <= SECP521R1
                || name >= BRAINPOOLP192R1 && name <= BRAINPOOLP512T1)) {
            return new NamedParameterSpec(name);
        }
        if (Simulator.currentPreview() != Preview.ALL || !(name >= ML_KEM_512 && name <= ML_KEM_1024
                || name >= ML_DSA_44 && name <= ML_DSA_87)) {
            CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
        }
        return new NamedParameterSpec(name);
    }

    public final short getName() {
        return name;
    }
}
