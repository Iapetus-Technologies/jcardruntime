// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.pqc;

import javacard.security.*;
import pro.javacard.engine.pqc.PilotKey;

public final class PQCKeyFactory {
    public static final short ATTR_SEED = 16384;

    private PQCKeyFactory() {}

    public static Key buildKey(short name, short attributes) throws CryptoException {
        return PilotKey.create(NamedParameterSpec.getInstance(name), attributes);
    }

    public static void generateKeyPair(PublicKey pub, PrivateKey priv) throws CryptoException {
        PilotKey.generate(null, pub, priv);
    }

    public static void generateKeyPair(PrivateKey seed, PublicKey pub, PrivateKey priv) throws CryptoException {
        PilotKey.generate(java.util.Objects.requireNonNull(seed), pub, priv);
    }
}
