// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.security.util;

import com.licel.jcardsim.base.ArrayViews;
import javacard.framework.SystemException;
import pro.javacard.engine.core.CardStorage;
import java.math.BigInteger;

public final class MonotonicCounter {
    private final byte[] bytes;
    private final byte type;

    private MonotonicCounter(short size, byte type) {
        this.type = type;
        bytes = CardStorage.allocate(size, type);
    }

    public static final MonotonicCounter getInstance(short size, byte type) throws SystemException {
        if (size < 1 || size > 8) {
            SystemException.throwIt(SystemException.ILLEGAL_VALUE);
        }
        return new MonotonicCounter(size, type);
    }

    public byte getMemoryType() {
        return type;
    }

    public short getSize() {
        return (short) bytes.length;
    }

    private BigInteger value() {
        return new BigInteger(1, bytes);
    }

    private static BigInteger read(byte[] data, short offset, short length) {
        var input = ArrayViews.read(data, offset, length);
        return new BigInteger(1, input.storage(), input.start(), length);
    }

    // Validate before the single write. Counter updates are outside applet transactions.
    private void increase(BigInteger next) {
        if (next.compareTo(value()) <= 0 || next.bitLength() > bytes.length * 8) {
            throw new ArithmeticException();
        }
        var encoded = next.toByteArray();
        byte[] fixed = new byte[bytes.length];
        int n = Math.min(bytes.length, encoded.length);
        System.arraycopy(encoded, encoded.length - n, fixed, fixed.length - n, n);
        System.arraycopy(fixed, 0, bytes, 0, bytes.length);
    }

    public short setValue(byte[] data, short offset, short length) throws ArithmeticException, ArrayIndexOutOfBoundsException {
        if (length > bytes.length) {
            throw new ArrayIndexOutOfBoundsException();
        }
        increase(read(data, offset, length));
        return (short) (offset + length);
    }

    public short get(byte[] data, short offset) throws ArrayIndexOutOfBoundsException {
        var dest = ArrayViews.write(data, offset, bytes.length, true);
        System.arraycopy(bytes, 0, dest.storage(), dest.start(), bytes.length);
        return (short) (offset + bytes.length);
    }

    public short incrementBy(short amount) throws ArithmeticException {
        increase(value().add(BigInteger.valueOf(amount)));
        return amount;
    }

    public short compareTo(byte[] data, short offset, short length) {
        return (short) value().compareTo(read(data, offset, length));
    }

    public short compareTo(MonotonicCounter other) throws NullPointerException {
        return (short) value().compareTo(other.value());
    }

    public boolean equalsMax() {
        for (byte b : bytes) {
            if (b != -1) {
                return false;
            }
        }
        return true;
    }
}
