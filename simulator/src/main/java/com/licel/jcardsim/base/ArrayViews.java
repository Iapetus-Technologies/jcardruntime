// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import javacard.framework.Shareable;
import pro.javacard.engine.core.ContextStackProxy;
import pro.javacard.engine.globalplatform.Context;

import java.util.Objects;
import java.util.WeakHashMap;

/** Byte arrays retain their JVM type and length. Instrumented accesses resolve to the original storage. */
public final class ArrayViews {
    private record View(byte[] storage, int start, int access, Context recipient) {}
    public record Slice(byte[] storage, int start) {}

    private final WeakHashMap<byte[], View> views = new WeakHashMap<>();

    public static boolean isView(Object array) {
        var card = Simulator.activeCard();
        return card != null && array instanceof byte[] && card.views.views.containsKey(array);
    }

    private static View lookup(Object array, int access) {
        var card = Simulator.activeCard();
        var view = card == null ? null : card.views.views.get(array);
        if (view != null && (!Objects.equals(view.recipient, card.activeContext()) || (access & ~view.access) != 0)) {
            throw new SecurityException("Array view access denied");
        }
        return view;
    }

    public static Object storage(Object object) {
        if (object instanceof byte[]) {
            var view = lookup(object, 0);
            if (view != null) {
                return view.storage;
            }
        }
        return object;
    }

    public static void checkContext(Object object) {
        if (object instanceof byte[]) {
            lookup(object, 0);
        }
    }

    public static void checkLength(Object array) {
        if (lookup(array, 0) == null) {
            Simulator.__checkArray(array);
        }
    }

    public static byte[] create(byte[] array, short offset, short length, short access, Shareable service) {
        Objects.requireNonNull(array);
        if (length < 0) {
            throw new NegativeArraySizeException();
        }
        if ((access & ~3) != 0 || access == 0) {
            throw new SecurityException("Invalid array view access");
        }
        var source = resolve(array, offset, length, access);
        var card = Simulator.activeCard();
        var context = service == null ? card.activeContext() : ContextStackProxy.recipient(service);
        byte[] token = new byte[length];
        card.views.views.put(token, new View(source.storage, source.start, access, context));
        return token;
    }

    private static Slice resolve(byte[] array, int offset, int length, int access) {
        var view = lookup(array, access);
        if (view == null) {
            Simulator.__checkArray(array);
        }
        if (offset < 0 || length < 0 || offset > array.length - length) {
            throw new ArrayIndexOutOfBoundsException();
        }
        return view == null ? new Slice(array, offset) : new Slice(view.storage, view.start + offset);
    }

    public static Slice read(byte[] array, int offset, int length) {
        return resolve(array, offset, length, 1);
    }

    public static Slice write(byte[] array, int offset, int length, boolean atomic) {
        var slice = resolve(array, offset, length, 2);
        if (atomic) {
            Simulator.recordArray(slice.storage, slice.start, length);
        }
        return slice;
    }

    public static int load(Object array, int index) {
        if (array instanceof boolean[] flags) {
            Simulator.__checkArray(flags);
            return flags[index] ? 1 : 0;
        }
        var slice = read((byte[]) array, index, 1);
        return slice.storage[slice.start];
    }

    public static void store(Object array, int index, int value) {
        if (array instanceof boolean[] flags) {
            Simulator.__beforeArray(flags, index, 1);
            flags[index] = (value & 1) != 0;
        } else {
            var slice = write((byte[]) array, index, 1, true);
            slice.storage[slice.start] = (byte) value;
        }
    }
}
