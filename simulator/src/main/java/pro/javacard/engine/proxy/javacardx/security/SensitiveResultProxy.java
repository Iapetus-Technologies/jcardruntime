// SPDX-FileCopyrightText: 2025 Martin Paljak <martin@martinpaljak.net>
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.proxy.javacardx.security;

public final class SensitiveResultProxy {
    private SensitiveResultProxy() { }

    public static void assertEquals(short val) {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

    public static void assertEquals(Object obj) {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

    public static void assertFalse() {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

    public static void assertGreaterThan(short val) {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

    public static void assertLessThan(short val) {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

    public static void assertNegative() {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

    public static void assertPositive() {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

    public static void assertTrue() {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

    public static void assertZero() {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

    public static void reset() {
        throw new UnsupportedOperationException("SensitiveResult tracking is not implemented");
    }

}
