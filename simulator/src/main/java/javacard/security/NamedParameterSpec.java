// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacard.security;

import com.licel.jcardsim.base.Simulator;
import pro.javacard.engine.Preview;

public class NamedParameterSpec implements AlgorithmParameterSpec {
    public static final short ML_KEM_512 = 1281, ML_KEM_768 = 1282, ML_KEM_1024 = 1283;
    public static final short ML_DSA_44 = 1793, ML_DSA_65 = 1794, ML_DSA_87 = 1795;
    private final short name;

    private NamedParameterSpec(short name) {
        this.name = name;
    }

    public static final NamedParameterSpec getInstance(short name) throws CryptoException {
        if (Simulator.currentPreview() != Preview.ALL || name != ML_KEM_768 && name != ML_DSA_65) {
            CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
        }
        return new NamedParameterSpec(name);
    }

    public final short getName() {
        return name;
    }
}
