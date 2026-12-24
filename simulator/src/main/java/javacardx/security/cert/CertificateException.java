// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.cert;

import javacard.framework.CardRuntimeException;

public class CertificateException extends CardRuntimeException {
    private static final long serialVersionUID = 1L;
    public static final short INVALID_ENCODING = 1, INVALID_PARAM = 2, MISSING_DATA = 3;
    public static final short INVALID_SIGNATURE = 4, PARSER_HANDLER_EXCEPTION = 5, PARSER_HANDLER_INVALID_KEY = 6;

    public CertificateException(short reason) {
        super(reason);
    }

    public static void throwIt(short reason) throws CertificateException {
        throw new CertificateException(reason);
    }
}
