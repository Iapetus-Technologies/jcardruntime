// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.derivation;

import javacard.security.AlgorithmParameterSpec;

public interface TLSKDFExpandLabelSpec extends AlgorithmParameterSpec {
    byte getAlgorithm();
    byte[] getSecret();
    short LABEL_PREFIX_TLS13 = 1, LABEL_PREFIX_DTLS13 = 2;
    short getLabelPrefix();
    byte[] getLabel();
    byte[] getContext();
    short getOutputLength();
}
