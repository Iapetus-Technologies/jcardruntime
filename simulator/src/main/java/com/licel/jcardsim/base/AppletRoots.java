// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import com.licel.jcardsim.crypto.KeyWithParameters;
import javacard.security.KeyPair;
import pro.javacard.engine.core.IsolatingClassReloader;
import pro.javacard.engine.globalplatform.EngineCRSApplet;
import pro.javacard.engine.globalplatform.EngineRegistryEntry;

import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

// Retain arrays reachable through loaded package statics or surviving isolated applet instances.
final class AppletRoots {
    private final Map<EngineRegistryEntry, Object> instances = new IdentityHashMap<>();
    private final Set<Class<?>> statics = new HashSet<>();

    void register(EngineRegistryEntry entry, Object applet) {
        instances.put(entry, applet);
    }

    void staticWrite(Class<?> owner) {
        if (owner.getClassLoader() instanceof IsolatingClassReloader) {
            statics.add(owner);
        }
    }

    Set<Object> remaining(EngineRegistryEntry removed) {
        instances.remove(removed);
        return reachable();
    }

    Set<Object> reachable() {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        var pending = new ArrayDeque<>(instances.values());
        for (var type : statics) {
            collect(type, null, pending);
        }
        while (!pending.isEmpty()) {
            var obj = pending.pop();
            if (!seen.add(obj)) {
                continue;
            }
            if (obj instanceof KeyPair pair) {
                // A pair can be the only live reference to either component.
                if (pair.getPublic() != null) {
                    pending.add(pair.getPublic());
                }
                if (pair.getPrivate() != null) {
                    pending.add(pair.getPrivate());
                }
            } else if (obj instanceof Object[] elements) {
                for (var element : elements) {
                    if (element != null) {
                        pending.add(element);
                    }
                }
            } else {
                collect(obj.getClass(), obj, pending);
            }
        }
        return seen;
    }

    private static boolean inspect(Class<?> type) {
        return type.getClassLoader() instanceof IsolatingClassReloader
                || type == EngineCRSApplet.class
                || javacardx.framework.nio.Buffer.class.isAssignableFrom(type)
                || KeyWithParameters.isKeyStorage(type)
                || type == pro.javacard.engine.core.GenericKey.class
                || pro.javacard.engine.core.CurveKey.class.isAssignableFrom(type)
                || type == javacardx.security.util.MonotonicCounter.class
                || type == javacardx.framework.time.TimeDuration.class;
    }

    private static void collect(Class<?> type, Object instance, ArrayDeque<Object> pending) {
        for (var c = type; c != null && inspect(c); c = c.getSuperclass()) {
            for (var field : c.getDeclaredFields()) {
                if (field.getType().isPrimitive() || Modifier.isStatic(field.getModifiers()) != (instance == null)) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object value = field.get(instance);
                    if (value != null) {
                        pending.add(value);
                    }
                } catch (IllegalAccessException e) {
                    throw new IllegalStateException("Cannot inspect applet field " + field, e);
                } catch (NoClassDefFoundError failedInitialization) {
                    // A class whose initializer failed cannot supply usable package state.
                    return;
                }
            }
        }
    }
}
