// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.bdh;

public interface BDHKeyAgreement {
    short generateSecret(byte[] key, short offset, short length, byte[] secret, short secretOffset,
                         byte[] output, short outputOffset, byte[] data, short dataOffset);
}
