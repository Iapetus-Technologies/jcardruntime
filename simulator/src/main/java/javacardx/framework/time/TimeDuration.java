// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.framework.time;

import com.licel.jcardsim.base.ArrayViews;
import com.licel.jcardsim.base.Simulator;
import javacard.framework.SystemException;
import pro.javacard.engine.core.CardStorage;
import java.math.BigInteger;
import java.nio.ByteBuffer;
import java.util.Arrays;

public final class TimeDuration {
    public static final short MICROS = 2, MILLIS = 3, SECONDS = 4, MINUTES = 5, HOURS = 6, DAYS = 7;
    private final byte[] data;
    private final byte type;

    private TimeDuration(byte type) {
        this.type = type;
        data = CardStorage.allocate(8, type);
    }

    public static TimeDuration getInstance(byte type) throws SystemException {
        return new TimeDuration(type);
    }

    public static TimeDuration getInstance(byte type, short amount, short unit) throws DateTimeException {
        long micros = amount * scale(unit);
        return new TimeDuration(type).update(micros);
    }

    private static long scale(short unit) {
        return switch (unit) {
            case MICROS -> 1;
            case MILLIS -> 1000;
            case SECONDS -> 1000000;
            case MINUTES -> 60000000;
            case HOURS -> 3600000000L;
            case DAYS -> 86400000000L;
            default -> throw new DateTimeException(DateTimeException.INVALID_UNIT);
        };
    }

    TimeDuration update(long micros) {
        Simulator.__beforeArray(data, 0, data.length);
        ByteBuffer.wrap(data).putLong(micros);
        return this;
    }

    private long value() {
        return ByteBuffer.wrap(data).getLong();
    }

    public byte getMemoryType() {
        return type;
    }

    public boolean isNegative() {
        return value() < 0;
    }

    public TimeDuration abs() throws ArithmeticException {
        return update(Math.absExact(value()));
    }

    public TimeDuration neg() throws ArithmeticException {
        return update(Math.negateExact(value()));
    }

    public TimeDuration reset() {
        return update(0);
    }

    public short compareTo(TimeDuration other) {
        return (short) Long.compare(value(), other.value());
    }

    public short compareTo(short amount, short unit) throws DateTimeException {
        return (short) Long.compare(value(), amount * scale(unit));
    }

    public TimeDuration minus(TimeDuration other) throws ArithmeticException {
        return update(Math.subtractExact(value(), other.value()));
    }

    public TimeDuration minus(short amount, short unit) throws DateTimeException, ArithmeticException {
        return update(Math.subtractExact(value(), amount * scale(unit)));
    }

    public TimeDuration plus(TimeDuration other) throws ArithmeticException {
        return update(Math.addExact(value(), other.value()));
    }

    public TimeDuration plus(short amount, short unit) throws DateTimeException, ArithmeticException {
        return update(Math.addExact(value(), amount * scale(unit)));
    }

    public TimeDuration set(byte[] input, short offset, short length, short unit) throws DateTimeException, ArithmeticException {
        var src = ArrayViews.read(input, offset, length);
        if (length == 0) {
            throw new DateTimeException(DateTimeException.INVALID_VALUE);
        }
        return update(Math.multiplyExact(new BigInteger(src.storage(), src.start(), length).longValueExact(), scale(unit)));
    }

    private byte[] encoded(short unit) {
        return BigInteger.valueOf(value() / scale(unit)).toByteArray();
    }

    public short toBytes(byte[] output, short offset, short length, short unit) throws DateTimeException {
        byte[] bytes = encoded(unit);
        if (bytes.length > length) {
            throw new IndexOutOfBoundsException();
        }
        var dest = ArrayViews.write(output, offset, length, true);
        int start = dest.start() + length - bytes.length;
        Arrays.fill(dest.storage(), dest.start(), start, (byte) (bytes[0] < 0 ? -1 : 0));
        System.arraycopy(bytes, 0, dest.storage(), start, bytes.length);
        return (short) (offset + length);
    }

    public short getByteLength(short unit) throws DateTimeException {
        return (short) encoded(unit).length;
    }
}
