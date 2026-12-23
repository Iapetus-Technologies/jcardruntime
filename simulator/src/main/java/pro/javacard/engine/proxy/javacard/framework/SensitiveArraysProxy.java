// SPDX-FileCopyrightText: 2026 Martin Paljak <martin@martinpaljak.net>
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.proxy.javacard.framework;

import javacard.framework.SystemException;

import java.util.Objects;

/**
 * ProxyClass for <code>SensitiveArrays</code>
 */
@SuppressWarnings("unused")
public final class SensitiveArraysProxy {
    private SensitiveArraysProxy() { }

    public static void assertIntegrity(Object obj) {
        Objects.requireNonNull(obj);
        SystemException.throwIt(SystemException.ILLEGAL_VALUE);
    }

    public static boolean isIntegritySensitive(Object obj) {
        Objects.requireNonNull(obj);
        return false;
    }

    public static boolean isIntegritySensitiveArraysSupported() {
        return false;
    }

    public static short clearArray(Object obj) {
        Objects.requireNonNull(obj);
        SystemException.throwIt(SystemException.ILLEGAL_VALUE);
        return 0;
    }

    public static Object makeIntegritySensitiveArray(byte type, byte memory, short length) {
        SystemException.throwIt(SystemException.ILLEGAL_USE);
        return null;
    }
}
