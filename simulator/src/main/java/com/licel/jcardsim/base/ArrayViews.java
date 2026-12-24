// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import javacard.framework.Shareable;
import pro.javacard.engine.core.ContextStackProxy;
import pro.javacard.engine.globalplatform.Context;

import java.util.Objects;
import java.util.WeakHashMap;

/** Primitive arrays retain their JVM type and length. Instrumented accesses resolve to the original storage. */
public final class ArrayViews {
    private record View(Object storage, int start, int access, Context recipient) {}
    public record Slice(byte[] storage, int start) {}

    private final WeakHashMap<Object, View> views = new WeakHashMap<>();

    public static boolean isView(Object array) {
        var card = Simulator.activeCard();
        return card != null && array != null && array.getClass().isArray() && card.views.views.containsKey(array);
    }

    public static short attributes(Object object) {
        if (!isView(object)) {
            javacard.framework.SystemException.throwIt(javacard.framework.SystemException.ILLEGAL_VALUE);
        }
        return (short) lookup(object, 0).access;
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
        if (object != null && object.getClass().isArray()) {
            var view = lookup(object, 0);
            if (view != null) {
                return view.storage;
            }
        }
        return object;
    }

    public static void checkContext(Object object) {
        if (object != null && object.getClass().isArray()) {
            lookup(object, 0);
        }
    }

    public static void checkLength(Object array) {
        if (lookup(array, 0) == null) {
            Simulator.__checkArray(array);
        }
    }

    public static Object create(Object array, short offset, short length, short access, Shareable service) {
        Objects.requireNonNull(array);
        if (length < 0) {
            throw new NegativeArraySizeException();
        }
        if ((access & ~3) != 0 || access == 0) {
            throw new SecurityException("Invalid array view access");
        }
        if (!(array instanceof byte[] || array instanceof short[] || array instanceof boolean[] || array instanceof int[])) {
            javacard.framework.SystemException.throwIt(javacard.framework.SystemException.ILLEGAL_VALUE);
        }
        var source = resolve(array, offset, length, access);
        var card = Simulator.activeCard();
        var context = service == null ? card.activeContext() : ContextStackProxy.recipient(service);
        Object token = java.lang.reflect.Array.newInstance(array.getClass().getComponentType(), length);
        card.views.views.put(token, new View(source.storage, source.start, access, context));
        return token;
    }

    private static View resolve(Object array, int offset, int length, int access) {
        var view = lookup(array, access);
        if (view == null) {
            Simulator.__checkArray(array);
        }
        if (offset < 0 || length < 0 || offset > java.lang.reflect.Array.getLength(array) - length) {
            throw new ArrayIndexOutOfBoundsException();
        }
        return view == null ? new View(array, offset, access, null) : new View(view.storage, view.start + offset, access, null);
    }

    public static Slice read(byte[] array, int offset, int length) {
        var view = resolve(array, offset, length, 1);
        return new Slice((byte[]) view.storage, view.start);
    }

    public static Slice write(byte[] array, int offset, int length, boolean atomic) {
        var slice = resolve(array, offset, length, 2);
        if (atomic) {
            Simulator.recordArray(slice.storage, slice.start, length);
        }
        return new Slice((byte[]) slice.storage, slice.start);
    }

    public static int load(Object array, int index) {
        var slice = resolve(array, index, 1, 1);
        if (slice.storage instanceof boolean[] flags) {
            return flags[slice.start] ? 1 : 0;
        }
        if (slice.storage instanceof short[] words) {
            return words[slice.start];
        }
        if (slice.storage instanceof int[] ints) {
            return ints[slice.start];
        }
        return ((byte[]) slice.storage)[slice.start];
    }

    public static void store(Object array, int index, int value) {
        var slice = resolve(array, index, 1, 2);
        Simulator.recordArray(slice.storage, slice.start, 1);
        if (slice.storage instanceof boolean[] flags) {
            flags[slice.start] = (value & 1) != 0;
        } else if (slice.storage instanceof short[] words) {
            words[slice.start] = (short) value;
        } else if (slice.storage instanceof int[] ints) {
            ints[slice.start] = value;
        } else {
            ((byte[]) slice.storage)[slice.start] = (byte) value;
        }
    }
}
