// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import javacard.security.CryptoException;

// Compile the 3.2 operation against the baseline before ASM merges the new API.
public interface IntermediateDigest {
    short doIntermediateMessageDigest(byte[] output, short offset) throws CryptoException;
}
