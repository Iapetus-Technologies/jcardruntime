// SPDX-FileCopyrightText: 2025 Martin Paljak <martin@martinpaljak.net>
// SPDX-FileCopyrightText: 2011 Licel LLC.
// Modified by JCardRuntime contributors in 2026.
// SPDX-License-Identifier: Apache-2.0
package com.licel.jcardsim.base;

import javacard.framework.JCSystem;
import javacard.framework.SystemException;

import pro.javacard.engine.globalplatform.Context;
import pro.javacard.engine.globalplatform.CardProfile;
import pro.javacard.engine.globalplatform.EngineRegistryEntry;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

// Manages transient and persistent memory
public final class TransientMemory {

    private record Allocation(byte event, Context context, Object token, int bytes) { }

    private final Map<Object, Allocation> memory = new IdentityHashMap<>();
    // A retained package array must not keep its deleted applet instance alive.
    private final Map<EngineRegistryEntry, Object> tokens = new IdentityHashMap<>();
    private final Deque<EngineRegistryEntry> current;
    private final Set<Object> globals = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<Object> retired = new HashSet<>();
    private Set<Object> pending;
    private int persistentLimit = Integer.MAX_VALUE;
    private int resetLimit = Integer.MAX_VALUE;
    private int deselectLimit = Integer.MAX_VALUE;

    void begin() {
        pending = Collections.newSetFromMap(new IdentityHashMap<>());
    }

    boolean fresh(Object array) {
        return pending != null && pending.contains(array);
    }

    void finish(boolean abort) {
        if (abort && !pending.isEmpty()) {
            for (var value : memory.keySet()) {
                if (value instanceof Object[] refs) {
                    for (int i = 0; i < refs.length; i++) {
                        if (pending.contains(refs[i])) {
                            refs[i] = null;
                        }
                    }
                }
            }
            for (var array : pending) {
                var allocation = memory.remove(array);
                if (allocation != null) {
                    account(allocation.event(), -allocation.bytes());
                    zero(array);
                }
            }
        }
        pending = null;
    }

    boolean global(Object value) {
        return globals.contains(value);
    }

    public TransientMemory() {
        this(new java.util.ArrayDeque<>());
    }

    TransientMemory(Deque<EngineRegistryEntry> current) {
        this.current = current;
    }

    // Profile budgets describe space available after boot, including the APDU buffer in the baseline.
    public void configure(CardProfile profile) {
        persistentLimit = budget(profile.persistentBytes(), sumPersistent);
        resetLimit = budget(profile.resetBytes(), sumCOR);
        deselectLimit = budget(profile.deselectBytes(), sumCOD);
    }

    private static int budget(int available, int baseline) {
        return (int) Math.min(Integer.MAX_VALUE, (long) available + baseline);
    }

    private int sumCOD;
    private int sumCOR;
    private int sumPersistent;

    // Registry of all allocated arrays (persistent and transient)
    // Key: Class Name -> Line Number -> List of arrays created/assigned there
    private final HashMap<String, HashMap<Integer, CopyOnWriteArrayList<WeakReference<Object>>>> allocations = new HashMap<>();

    public void registerAllocation(Object array, String className, int line) {
        allocations.computeIfAbsent(className, k -> new HashMap<>())
                .computeIfAbsent(line, k -> new CopyOnWriteArrayList<>())
                .add(new WeakReference<>(array));
    }

    public Object getBuffer(String className, int line) {
        var classMap = allocations.get(className);
        if (classMap == null) {
            return null;
        }

        var list = classMap.get(line);
        if (list == null || list.isEmpty()) {
            return null;
        }

        // Return the last allocated/assigned buffer that is still alive
        for (int i = list.size() - 1; i >= 0; i--) {
            Object buf = list.get(i).get();
            if (buf != null) {
                return buf;
            }
        }
        return null;
    }

    void checkSpace(int length, int width, byte event) {
        if (length < 0) {
            throw new NegativeArraySizeException();
        }
        int available = switch (event) {
            case JCSystem.CLEAR_ON_RESET -> getAvailableTransientResetMemory();
            case JCSystem.CLEAR_ON_DESELECT -> getAvailableTransientDeselectMemory();
            case JCSystem.MEMORY_TYPE_PERSISTENT -> getAvailablePersistentMemory();
            default -> throw new SystemException(SystemException.ILLEGAL_VALUE);
        };
        if (length > available / width) {
            if (event == JCSystem.MEMORY_TYPE_PERSISTENT) {
                throw new OutOfMemoryError("Simulated persistent memory exhausted");
            }
            SystemException.throwIt(SystemException.NO_TRANSIENT_SPACE);
        }
    }

    /**
     * @param length the length of the array
     * @param event  the <code>CLEAR_ON...</code> event which causes the array elements to be cleared
     * @return the new transient array
     * @see javacard.framework.JCSystem#makeTransientBooleanArray(short, byte)
     */
    public boolean[] makeBooleanArray(short length, byte event, Context owner) {
        return makeBooleanArray((int) length, event, owner);
    }

    boolean[] makeBooleanArray(int length, byte event, Context owner) {
        checkSpace(length, 1, event);
        boolean[] array = new boolean[length];
        storeArray(array, event, owner, length * 1);
        return array;
    }

    /**
     * @param length the length of the array
     * @param event  the <code>CLEAR_ON...</code> event which causes the array elements to be cleared
     * @return the new transient array
     * @see javacard.framework.JCSystem#makeTransientByteArray(short, byte)
     */
    public byte[] makeByteArray(int length, byte event, Context owner) {
        checkSpace(length, 1, event);
        byte[] array = new byte[length];
        storeArray(array, event, owner, length * 1);
        return array;
    }

    /**
     * @param length the length of the array
     * @param event  the <code>CLEAR_ON...</code> event which causes the array elements to be cleared
     * @return the new transient array
     * @see javacard.framework.JCSystem#makeTransientShortArray(short, byte)
     */
    public short[] makeShortArray(int length, byte event, Context owner) {
        checkSpace(length, 2, event);
        short[] array = new short[length];
        storeArray(array, event, owner, length * 2);
        return array;
    }

    /**
     * @param length the length of the array
     * @param event  the <code>CLEAR_ON...</code> event which causes the array elements to be cleared
     * @return the new transient array
     * @see javacard.framework.JCSystem#makeTransientObjectArray(short, byte)
     */
    public Object[] makeObjectArray(int length, byte event, Context owner) {
        checkSpace(length, 2, event);
        Object[] array = new Object[length];
        storeArray(array, event, owner, length * 2);
        return array;
    }

    /**
     * @param type   the array type - must be one of : ARRAY_TYPE_BOOLEAN, ARRAY_TYPE_BYTE, ARRAY_TYPE_SHORT, ARRAY_TYPE_INT, or ARRAY_TYPE_OBJECT
     * @param length the length of the global transient array
     * @return the new transient Object array
     * @see javacard.framework.JCSystem#makeGlobalArray(byte, short)
     */
    public Object makeGlobalArray(byte type, short length) {
        Object array = null;
        switch (type) {
            case JCSystem.ARRAY_TYPE_BOOLEAN:
                array = makeBooleanArray(length, JCSystem.CLEAR_ON_RESET, Context.JCRE);
                break;
            case JCSystem.ARRAY_TYPE_BYTE:
                array = makeByteArray(length, JCSystem.CLEAR_ON_RESET, Context.JCRE);
                break;
            case JCSystem.ARRAY_TYPE_SHORT:
                array = makeShortArray(length, JCSystem.CLEAR_ON_RESET, Context.JCRE);
                break;
            case JCSystem.ARRAY_TYPE_OBJECT:
                array = makeObjectArray(length, JCSystem.CLEAR_ON_RESET, Context.JCRE);
                break;
            case JCSystem.ARRAY_TYPE_INT:
                checkSpace(length, 4, JCSystem.CLEAR_ON_RESET);
                array = new int[length];
                storeArray(array, JCSystem.CLEAR_ON_RESET, Context.JCRE, length * 4);
                break;
            default:
                SystemException.throwIt(SystemException.ILLEGAL_VALUE);
        }

        globals.add(array);
        return array;
    }

    /**
     * @param theObj the object being queried
     * @return <code>NOT_A_TRANSIENT_OBJECT</code>, <code>CLEAR_ON_RESET</code>, or <code>CLEAR_ON_DESELECT</code>
     * @see javacard.framework.JCSystem#isTransient(Object)
     */
    public byte isTransient(Object theObj) {
        var allocation = memory.get(theObj);
        return allocation == null ? JCSystem.NOT_A_TRANSIENT_OBJECT : allocation.event();
    }

    public int[] transientInts(short length, byte event) {
        var card = Simulator.current();
        if (event != JCSystem.CLEAR_ON_RESET && event != JCSystem.CLEAR_ON_DESELECT) {
            javacard.framework.SystemException.throwIt(javacard.framework.SystemException.ILLEGAL_VALUE);
        }
        if (event == JCSystem.CLEAR_ON_DESELECT && !card.isSelectedContext(card.activeContext())) {
            javacard.framework.SystemException.throwIt(javacard.framework.SystemException.ILLEGAL_TRANSIENT);
        }
        checkSpace(length, 4, event);
        int[] data = new int[length];
        storeArray(data, event, card.activeContext(), 4 * length);
        return data;
    }

    void storeArray(Object array, byte event, Context owner, int bytes) {
        var instance = current.peek();
        var token = instance == null ? null : tokens.computeIfAbsent(instance, ignored -> new Object());
        if (pending != null && event == JCSystem.MEMORY_TYPE_PERSISTENT && token != null) {
            pending.add(array);
        }
        memory.put(array, new Allocation(event, owner, token, bytes));
        account(event, bytes);
    }

    private void account(byte event, int bytes) {
        switch (event) {
            case JCSystem.CLEAR_ON_DESELECT -> sumCOD += bytes;
            case JCSystem.CLEAR_ON_RESET -> sumCOR += bytes;
            default -> sumPersistent += bytes;
        }
    }

    void checkAccess(Object array, Simulator card) {
        var allocation = memory.get(array);
        if (allocation == null || allocation.context() == null || allocation.context() == Context.JCRE) {
            return;
        }
        if (!allocation.context().equals(card.activeContext()) ||
                (allocation.event() == JCSystem.CLEAR_ON_DESELECT && !card.isSelectedContext(allocation.context()))) {
            throw new SecurityException("Array access outside owning applet context");
        }
    }

    void release(EngineRegistryEntry removed, Set<Object> retained) {
        var token = tokens.remove(removed);
        if (token != null) {
            retired.add(token);
        }
        sweep(retained, false);
    }

    void sweep(Set<Object> retained, boolean requested) {
        var survivors = new HashSet<>();
        memory.entrySet().removeIf(entry -> {
            var allocation = entry.getValue();
            if (allocation.token() == null || !requested && !retired.contains(allocation.token())) {
                return false;
            }
            if (retained.contains(entry.getKey())) {
                if (retired.contains(allocation.token())) {
                    survivors.add(allocation.token());
                }
                return false;
            }
            globals.remove(entry.getKey());
            account(allocation.event(), -allocation.bytes());
            zero(entry.getKey());
            return true;
        });
        retired.retainAll(survivors);
    }

    void clearOnDeselect(Context owner) {
        memory.forEach((array, allocation) -> {
            if (allocation.event() == JCSystem.CLEAR_ON_DESELECT && java.util.Objects.equals(owner, allocation.context())) {
                zero(array);
            }
        });
    }

    void clearOnDeselect() {
        memory.forEach((array, allocation) -> {
            if (allocation.event() == JCSystem.CLEAR_ON_DESELECT) {
                zero(array);
            }
        });
    }

    void clearOnReset() {
        memory.forEach((array, allocation) -> {
            if (allocation.event() != JCSystem.MEMORY_TYPE_PERSISTENT) {
                zero(array);
            }
        });
    }

    private static void zero(Object obj) {
        if (obj instanceof byte[] bytes) {
            Arrays.fill(bytes, (byte) 0);
        } else if (obj instanceof int[] ints) {
            Arrays.fill(ints, 0);
        } else if (obj instanceof short[] shorts) {
            Arrays.fill(shorts, (short) 0);
        } else if (obj instanceof Object[] objects) {
            Arrays.fill(objects, null);
        } else if (obj instanceof boolean[] booleans) {
            Arrays.fill(booleans, false);
        }
    }

    public int getSumCOD() {
        return sumCOD;
    }

    public int getSumCOR() {
        return sumCOR;
    }

    public int getSumPersistent() {
        return sumPersistent;
    }

    /**
     * @see javacard.framework.JCSystem#getAvailableMemory(byte)
     */
    public int getAvailableTransientResetMemory() {
        return resetLimit - sumCOR;
    }

    /**
     * @see javacard.framework.JCSystem#getAvailableMemory(byte)
     */
    public int getAvailableTransientDeselectMemory() {
        return deselectLimit - sumCOD;
    }

    /**
     * @see javacard.framework.JCSystem#getAvailableMemory(byte)
     */
    public int getAvailablePersistentMemory() {
        return persistentLimit - sumPersistent;
    }

}
