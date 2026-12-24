// SPDX-FileCopyrightText: 2026 Martin Paljak <martin@martinpaljak.net>
// SPDX-FileCopyrightText: 2015 Licel Corporation.
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.proxy.javacard.security;

import com.licel.jcardsim.crypto.KeyAgreementImpl;
import javacard.security.CryptoException;
import javacard.security.KeyAgreement;

/**
 * ProxyClass for <code>KeyAgreement</code>
 *
 * @see KeyAgreement
 */
public class KeyAgreementProxy {
    public static final byte ALG_XDH = 8;
    public static final byte ALG_EC_BDH_SECP256R1 = 11;

    public static final KeyAgreement getInstance(byte algorithm, boolean externalAccess) throws CryptoException {
        pro.javacard.engine.core.AppletApi.checkIdentifier("javacard/security/KeyAgreement", "ALG_", algorithm);
        if (algorithm == ALG_XDH) {
            return new pro.javacard.engine.core.CurveKey.Agreement();
        }
        KeyAgreement instance = KeyAgreementImpl.getInstance(algorithm);
        if (instance == null) {
            CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
        }
        return instance;
    }
}
