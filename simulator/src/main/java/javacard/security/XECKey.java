// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacard.security;

public interface XECKey {
    NamedParameterSpec getParams();
    short getEncodingLength();
    short getEncoded(byte[] output, short offset);
    void setEncoded(byte[] input, short offset, short length) throws CryptoException;
}
