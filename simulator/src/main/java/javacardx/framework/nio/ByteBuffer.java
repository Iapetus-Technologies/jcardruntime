// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.framework.nio;

import com.licel.jcardsim.base.ArrayViews;
import com.licel.jcardsim.base.Simulator;
import java.util.Objects;

public abstract class ByteBuffer extends Buffer {
    ByteBuffer(java.nio.ByteBuffer buffer) {
        super(buffer);
    }

    ByteBuffer(java.nio.ByteBuffer buffer, byte[] backing) {
        super(buffer, backing);
    }

    public static ByteBuffer allocateDirect(int capacity) {
        return new Storage(java.nio.ByteBuffer.allocateDirect(capacity));
    }

    public static ByteBuffer wrap(byte[] array, int offset, int length) {
        Simulator.__checkReference(array);
        Simulator.__checkArray(array);
        return new Storage(java.nio.ByteBuffer.wrap(array, offset, length));
    }

    public static ByteBuffer wrap(byte[] array) {
        return wrap(array, 0, array.length);
    }

    public final ByteOrder order() {
        return buffer.order() == java.nio.ByteOrder.BIG_ENDIAN ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
    }

    public final ByteBuffer order(ByteOrder order) {
        buffer.order(Objects.requireNonNull(order) == ByteOrder.BIG_ENDIAN
                ? java.nio.ByteOrder.BIG_ENDIAN : java.nio.ByteOrder.LITTLE_ENDIAN);
        return this;
    }

    @Override
    public final boolean hasArray() {
        return buffer.hasArray();
    }

    @Override
    public final byte[] array() {
        checkArray();
        return buffer.array();
    }

    @Override
    public final int arrayOffset() {
        checkArray();
        return buffer.arrayOffset();
    }

    private void checkArray() {
        if (isReadOnly() && !isDirect()) {
            throw new ReadOnlyBufferException();
        }
        if (hasArray()) {
            Simulator.__checkArray(buffer.array());
        }
    }

    @Override
    public abstract boolean isDirect();

    @Override
    public boolean equals(Object other) {
        return other instanceof ByteBuffer b && buffer.equals(b.buffer);
    }

    @Override
    public int hashCode() {
        return buffer.hashCode();
    }

    public int compareTo(ByteBuffer other) {
        return buffer.compareTo(other.buffer);
    }

    final void check(int index, int size, boolean write, boolean relative) {
        if (write && isReadOnly()) {
            throw new ReadOnlyBufferException();
        }
        if (relative && size > remaining()) {
            if (write) {
                throw new BufferOverflowException();
            }
            throw new BufferUnderflowException();
        }
        Objects.checkFromIndexSize(index, size, limit());
        if (backing != null) {
            Simulator.__checkArray(backing);
        }
        if (hasArray()) {
            if (write) {
                Simulator.__beforeArray(buffer.array(), buffer.arrayOffset() + index, size);
            } else {
                Simulator.__checkArray(buffer.array());
            }
        }
    }

    public ByteBuffer get(byte[] dest, int offset, int length) {
        Objects.checkFromIndexSize(offset, length, dest.length);
        check(position(), length, false, true);
        var out = ArrayViews.write(dest, offset, length, true);
        buffer.get(out.storage(), out.start(), length);
        return this;
    }

    public ByteBuffer get(byte[] dest) {
        return get(dest, 0, dest.length);
    }

    public ByteBuffer put(ByteBuffer source) {
        if (source == this) {
            throw new IllegalArgumentException();
        }
        source.check(source.position(), source.remaining(), false, true);
        check(position(), source.remaining(), true, true);
        buffer.put(source.buffer);
        return this;
    }

    public ByteBuffer put(byte[] source) {
        return put(source, 0, source.length);
    }

    public ByteBuffer put(byte[] source, int offset, int length) {
        var input = ArrayViews.read(source, offset, length);
        check(position(), length, true, true);
        buffer.put(input.storage(), input.start(), length);
        return this;
    }

    public abstract ByteBuffer asReadOnlyBuffer();
    public abstract ByteBuffer compact();
    @Override
    public abstract ByteBuffer slice();
    public abstract byte get();
    public abstract ByteBuffer put(byte value);
    public abstract byte get(int index);
    public abstract ByteBuffer put(int index, byte value);
    public abstract short getShort();
    public abstract ByteBuffer putShort(short value);
    public abstract short getShort(int index);
    public abstract ByteBuffer putShort(int index, short value);
    public abstract int getInt();
    public abstract ByteBuffer putInt(int value);
    public abstract int getInt(int index);
    public abstract ByteBuffer putInt(int index, int value);

    private static final class Storage extends ByteBuffer {
        Storage(java.nio.ByteBuffer buffer, byte[] backing) {
            super(buffer, backing);
        }

        Storage(java.nio.ByteBuffer buffer) {
            super(buffer);
        }

        @Override
        public boolean isReadOnly() {
            return buffer.isReadOnly();
        }

        @Override
        public boolean isDirect() {
            return buffer.isDirect();
        }

        @Override
        public ByteBuffer asReadOnlyBuffer() {
            return new Storage(buffer.asReadOnlyBuffer(), backing);
        }

        @Override
        public ByteBuffer slice() {
            return new Storage(buffer.slice(), backing);
        }

        @Override
        public ByteBuffer compact() {
            check(0, remaining(), true, false);
            buffer.compact();
            return this;
        }

        @Override
        public byte get() {
            check(position(), 1, false, true);
            return buffer.get();
        }

        @Override
        public ByteBuffer put(byte value) {
            check(position(), 1, true, true);
            buffer.put(value);
            return this;
        }

        @Override
        public byte get(int index) {
            check(index, 1, false, false);
            return buffer.get(index);
        }

        @Override
        public ByteBuffer put(int index, byte value) {
            check(index, 1, true, false);
            buffer.put(index, value);
            return this;
        }

        @Override
        public short getShort() {
            check(position(), 2, false, true);
            return buffer.getShort();
        }

        @Override
        public ByteBuffer putShort(short value) {
            check(position(), 2, true, true);
            buffer.putShort(value);
            return this;
        }

        @Override
        public short getShort(int index) {
            check(index, 2, false, false);
            return buffer.getShort(index);
        }

        @Override
        public ByteBuffer putShort(int index, short value) {
            check(index, 2, true, false);
            buffer.putShort(index, value);
            return this;
        }

        @Override
        public int getInt() {
            check(position(), 4, false, true);
            return buffer.getInt();
        }

        @Override
        public ByteBuffer putInt(int value) {
            check(position(), 4, true, true);
            buffer.putInt(value);
            return this;
        }

        @Override
        public int getInt(int index) {
            check(index, 4, false, false);
            return buffer.getInt(index);
        }

        @Override
        public ByteBuffer putInt(int index, int value) {
            check(index, 4, true, false);
            buffer.putInt(index, value);
            return this;
        }
    }
}
