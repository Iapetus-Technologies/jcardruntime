// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.crypto;

import javacard.security.MessageDigest;
import javacard.security.CryptoException;
import org.bouncycastle.crypto.Digest;
import org.bouncycastle.crypto.digests.*;

final class RsaParameters {
    static final byte PSS = 23;
    static final byte OAEP = 24;

    private RsaParameters() {}

    static Digest digest(byte id, byte fallback) {
        return switch (id == -1 ? fallback : id) {
            case MessageDigest.ALG_SHA -> new SHA1Digest();
            case MessageDigest.ALG_SHA_224 -> new SHA224Digest();
            case MessageDigest.ALG_SHA_256 -> new SHA256Digest();
            case MessageDigest.ALG_SHA_384 -> new SHA384Digest();
            case MessageDigest.ALG_SHA_512 -> new SHA512Digest();
            default -> throw new CryptoException(CryptoException.NO_SUCH_ALGORITHM);
        };
    }
}
