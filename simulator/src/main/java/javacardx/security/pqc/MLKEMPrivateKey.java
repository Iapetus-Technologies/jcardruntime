// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.pqc;

import javacard.security.PrivateKey;

public interface MLKEMPrivateKey extends EncodableKey, PrivateKey {
    short getPublicKey(byte[] out, short offset);
}
