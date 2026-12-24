// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.framework.time;

import javacard.framework.CardRuntimeException;

public class DateTimeException extends CardRuntimeException {
    private static final long serialVersionUID = 1L;
    public static final short INVALID_VALUE = 1, INVALID_UNIT = 2;

    public DateTimeException(short reason) {
        super(reason);
    }

    public static void throwIt(short reason) throws DateTimeException {
        throw new DateTimeException(reason);
    }
}
