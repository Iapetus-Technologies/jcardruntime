// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import com.licel.jcardsim.base.Simulator;
import javacard.framework.JCSystem;
import javacard.framework.SystemException;

public final class CardStorage {
    private CardStorage() {}

    public static byte[] allocate(int size, byte memoryType) {
        if (memoryType == JCSystem.MEMORY_TYPE_PERSISTENT) {
            return Simulator.__allocate_bytes(size);
        }
        if (memoryType != JCSystem.MEMORY_TYPE_TRANSIENT_RESET && memoryType != JCSystem.MEMORY_TYPE_TRANSIENT_DESELECT) {
            SystemException.throwIt(SystemException.ILLEGAL_VALUE);
        }
        return JCSystem.makeTransientByteArray((short) size, memoryType);
    }
}
