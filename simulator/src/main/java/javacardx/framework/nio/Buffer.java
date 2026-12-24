// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.framework.nio;

public abstract class Buffer {
    final java.nio.ByteBuffer buffer;
    // Keep wrapped arrays reachable through the card's managed heap scanner.
    final byte[] backing;

    Buffer(java.nio.ByteBuffer buffer) {
        this(buffer, buffer.hasArray() ? buffer.array() : null);
    }

    Buffer(java.nio.ByteBuffer buffer, byte[] backing) {
        this.buffer = buffer;
        this.backing = backing;
    }

    public final int capacity() {
        return buffer.capacity();
    }

    public final int position() {
        return buffer.position();
    }

    public final Buffer position(int value) {
        buffer.position(value);
        return this;
    }

    public final int limit() {
        return buffer.limit();
    }

    public final Buffer limit(int value) {
        buffer.limit(value);
        return this;
    }

    public final Buffer clear() {
        buffer.clear();
        return this;
    }

    public final Buffer flip() {
        buffer.flip();
        return this;
    }

    public final Buffer rewind() {
        buffer.rewind();
        return this;
    }

    public final int remaining() {
        return buffer.remaining();
    }

    public final boolean hasRemaining() {
        return buffer.hasRemaining();
    }

    public abstract boolean isReadOnly();
    public abstract boolean hasArray();
    public abstract Object array();
    public abstract int arrayOffset();
    public abstract boolean isDirect();
    public abstract Buffer slice();
}
