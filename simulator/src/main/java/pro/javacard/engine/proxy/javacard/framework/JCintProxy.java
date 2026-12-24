// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.proxy.javacard.framework;

import com.licel.jcardsim.base.ArrayViews;
import com.licel.jcardsim.base.Simulator;
import javacard.framework.Shareable;

public final class JCintProxy {
    private JCintProxy() {}

    public static int makeInt(byte a, byte b, byte c, byte d) {
        return a << 24 | (b & 255) << 16 | (c & 255) << 8 | d & 255;
    }

    public static int makeInt(short a, short b) {
        return a << 16 | b & 65535;
    }

    public static int getInt(byte[] array, short offset) {
        var src = ArrayViews.read(array, offset, 4);
        return java.nio.ByteBuffer.wrap(src.storage()).getInt(src.start());
    }

    public static short setInt(byte[] array, short offset, int value) {
        var dest = ArrayViews.write(array, offset, 4, true);
        java.nio.ByteBuffer.wrap(dest.storage()).putInt(dest.start(), value);
        return (short) (offset + 4);
    }

    public static int[] makeTransientIntArray(short length, byte event) {
        return Simulator.current().getTransientMemory().transientInts(length, event);
    }

    public static int[] makeIntArrayView(int[] array, short offset, short length, short attrs, Shareable service) {
        return (int[]) ArrayViews.create(array, offset, length, attrs, service);
    }
}
