// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacard.framework;

import com.licel.jcardsim.base.Simulator;
import java.io.IOException;

public final class Resources {
    private static final Resources INSTANCE = new Resources();

    private Resources() {}

    public static Resources getResources() {
        return INSTANCE;
    }

    private byte[] data(short id) throws IOException {
        return ((Simulator) Simulator.current()).resource(id);
    }

    public short getSize(short id) throws IOException {
        return (short) data(id).length;
    }

    public byte[] getView(short id) throws IOException {
        return getView(id, (short) 0, getSize(id));
    }

    public byte[] getView(short id, short offset, short length) throws IOException {
        var bytes = data(id);
        if (offset < 0 || length < 0 || offset + length > bytes.length) {
            throw new IOException();
        }
        return (byte[]) com.licel.jcardsim.base.ArrayViews.create(bytes, offset, length, (short) 1, null);
    }
}
