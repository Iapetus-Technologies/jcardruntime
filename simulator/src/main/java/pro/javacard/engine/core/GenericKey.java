// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import com.licel.jcardsim.base.ArrayViews;
import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import java.util.Arrays;

public final class GenericKey implements GenericSecretKey {
    private final byte[] data;
    private final byte memory;

    public GenericKey(short bits, byte memory) {
        if (Simulator.currentVersion().versionWord() < 0x0301 || bits <= 0 || bits % 8 != 0) {
            CryptoException.throwIt(CryptoException.NO_SUCH_ALGORITHM);
        }
        this.memory = memory;
        data = CardStorage.allocate(bits / 8 + 2, memory);
    }

    public byte memory() {
        return memory;
    }

    @Override
    public byte getType() {
        return 42;
    }

    @Override
    public short getSize() {
        return (short) ((data.length - 2) * 8);
    }

    @Override
    public void clearKey() {
        Simulator.__beforeArray(data, 0, data.length);
        Arrays.fill(data, (byte) 0);
    }

    @Override
    public boolean isInitialized() {
        return data[0] != 0 || data[1] != 0;
    }

    @Override
    public void setKey(byte[] in, short offset, short length) {
        if (length <= 0 || length > data.length - 2) {
            CryptoException.throwIt(CryptoException.ILLEGAL_VALUE);
        }
        var source = ArrayViews.read(in, offset, length);
        clearKey();
        System.arraycopy(source.storage(), source.start(), data, 2, length);
        data[0] = (byte) (length >>> 8);
        data[1] = (byte) length;
    }

    @Override
    public short getKey(byte[] out, short offset) {
        if (!isInitialized()) {
            CryptoException.throwIt(CryptoException.UNINITIALIZED_KEY);
        }
        short length = (short) (data[0] << 8 | data[1] & 255);
        var dest = ArrayViews.write(out, offset, length, true);
        System.arraycopy(data, 2, dest.storage(), dest.start(), length);
        return length;
    }
}
