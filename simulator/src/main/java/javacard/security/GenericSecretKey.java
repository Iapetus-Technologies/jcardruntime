// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacard.security;

public interface GenericSecretKey extends SecretKey {
    void setKey(byte[] input, short offset, short length) throws CryptoException, NullPointerException, ArrayIndexOutOfBoundsException;
    short getKey(byte[] output, short offset);
}
