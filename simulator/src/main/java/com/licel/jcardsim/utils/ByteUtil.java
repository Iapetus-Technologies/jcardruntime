// SPDX-FileCopyrightText: 2014 Robert Bachmann
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.utils;

import java.util.HexFormat;

/**
 * Utility methods for dealing with byte arrays.
 */
public final class ByteUtil {

    public static String hex(byte[] bytes) {
        return HexFormat.of().formatHex(bytes);
    }

    public static byte[] hex(String str) {
        return HexFormat.of().parseHex(str);
    }

    /**
     * Extract status word from APDU
     *
     * @param apduBuffer APDU bytes
     * @return status word
     * @throws java.lang.NullPointerException     if <code>apduBuffer</code> is null
     * @throws java.lang.IllegalArgumentException if <code>apduBuffer.length</code>  is &lt; 2
     */
    public static short getSW(byte[] apduBuffer) {
        if (apduBuffer == null) {
            throw new NullPointerException("bytes");
        }
        if (apduBuffer.length < 2) {
            throw new IllegalArgumentException("bytes.length must be at least 2");
        }
        return getShort(apduBuffer, apduBuffer.length - 2);
    }

    /**
     * Read short from array
     *
     * @param bArray byte array
     * @param offset offset
     * @return short value
     * @see javacard.framework.Util#getShort(byte[], short)
     */
    public static short getShort(byte[] bArray, int offset) {
        return (short) (((short) bArray[offset] << 8) + ((short) bArray[offset + 1] & 0xff));
    }

    public static byte[] byteArray(String value) {
        return org.bouncycastle.util.encoders.Hex.decode(value);
    }

    public static String hexString(byte[] data) {
        return hexString(data, 0, data.length);
    }

    public static String hexString(byte[] data, int offset, int length) {
        java.util.Objects.checkFromIndexSize(offset, length, data.length);
        return HexFormat.of().withUpperCase().formatHex(data, offset, offset + length);
    }

    public static void requireSW(byte[] response, short expected) {
        requireSW(response, Short.toUnsignedInt(expected));
    }

    public static void requireSW(byte[] response, int expected) {
        int actual = Short.toUnsignedInt(getSW(response));
        if (actual != expected) {
            throw new AssertionError("Expected status word %04X but got %04X".formatted(expected, actual));
        }
    }

    private ByteUtil() {
    }
}
