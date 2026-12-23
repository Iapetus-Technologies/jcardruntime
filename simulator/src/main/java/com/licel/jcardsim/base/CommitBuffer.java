// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import javacard.framework.TransactionException;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;

// First-write undo log. Keys are object identities, including Class objects for static fields.
final class CommitBuffer {
    private final IdentityHashMap<Object, Map<Object, Object>> originals = new IdentityHashMap<>();
    private int used;

    short remaining() {
        return (short) (Short.MAX_VALUE - used);
    }

    private static int width(Class<?> type) {
        if (type == byte.class || type == boolean.class) {
            return 1;
        }
        return type == int.class ? 4 : 2;
    }

    private void reserve(int bytes) {
        if (bytes > remaining()) {
            TransactionException.throwIt(TransactionException.BUFFER_FULL);
        }
        used += bytes;
    }

    void array(Object array, int start, int length) {
        if (start < 0 || length < 0 || start > Array.getLength(array) - length) {
            throw new ArrayIndexOutOfBoundsException();
        }
        var entries = originals.computeIfAbsent(array, ignored -> new HashMap<>());
        int fresh = 0;
        for (int i = start; i < start + length; i++) {
            if (!entries.containsKey(i)) {
                fresh++;
            }
        }
        // Reserve the whole operation before changing either the array or the undo log.
        reserve(fresh * width(array.getClass().getComponentType()));
        for (int i = start; i < start + length; i++) {
            if (!entries.containsKey(i)) {
                entries.put(i, Array.get(array, i));
            }
        }
    }

    void field(Object receiver, Class<?> owner, String name) {
        try {
            Field field = resolve(owner, name);
            if (Modifier.isFinal(field.getModifiers())) {
                return;
            }
            Object key = Modifier.isStatic(field.getModifiers()) ? field.getDeclaringClass() : receiver;
            var entries = originals.computeIfAbsent(key, ignored -> new HashMap<>());
            if (!entries.containsKey(field)) {
                field.setAccessible(true);
                Object value = field.get(receiver);
                reserve(width(field.getType()));
                entries.put(field, value);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Cannot record persistent field " + name, e);
        }
    }

    private static Field resolve(Class<?> owner, String name) throws NoSuchFieldException {
        for (Class<?> type = owner; type != null; type = type.getSuperclass()) {
            try {
                return type.getDeclaredField(name);
            } catch (NoSuchFieldException ignored) {
                // A bytecode field reference can name a subclass of the declaring class.
            }
        }
        throw new NoSuchFieldException(name);
    }

    void restore() {
        for (var target : originals.entrySet()) {
            for (var change : target.getValue().entrySet()) {
                if (change.getKey() instanceof Field field) {
                    try {
                        field.set(target.getKey(), change.getValue());
                    } catch (IllegalAccessException e) {
                        throw new IllegalStateException("Cannot restore " + field, e);
                    }
                } else {
                    Array.set(target.getKey(), (Integer) change.getKey(), change.getValue());
                }
            }
        }
    }
}
