// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.pqc;

import javacard.security.*;

public interface EncodableKey extends Key {
    NamedParameterSpec getParams();
    @Override
    void clearKey();
    short getEncodingLength();
    short getEncoded(byte[] out, short offset);
    void setEncoded(byte[] in, short offset, short length) throws CryptoException;
}
