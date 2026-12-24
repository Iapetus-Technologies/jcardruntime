// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.pqc;

import com.licel.jcardsim.base.ArrayViews;
import javacard.security.*;
import java.util.Arrays;
import java.util.Objects;

import static javacard.security.CryptoException.*;

public abstract class KemService {
    private final short secretSize;
    private final short publicSize;

    protected KemService(short secretSize, short publicSize) {
        this.secretSize = secretSize;
        this.publicSize = publicSize;
    }

    public static KemService mlKem(short name, boolean expand) {
        return new MlKem(name, expand);
    }

    public short sharedSecretSize() {
        return secretSize;
    }

    public abstract short cipherTextSize();
    public abstract byte[] read(PublicKey key);
    public abstract short send(byte[] encoded, byte[] ct, short pos, Output output);
    public abstract short receive(PrivateKey key, byte[] ct, short pos, Output output);

    public interface Output {
        short store(byte[] bytes);
    }

    public Output output(byte[] out, short offset) {
        var slice = ArrayViews.write(out, offset, secretSize, true);
        return bytes -> {
            System.arraycopy(bytes, 0, slice.storage(), slice.start(), bytes.length);
            return (short) bytes.length;
        };
    }

    public Output output(SecretKey out, short from, short to) {
        Objects.requireNonNull(out);
        short size = (short) (to - from);
        if (from < 0 || to > secretSize || to <= from || size * 8 != out.getSize()) {
            throwIt(ILLEGAL_VALUE);
        }
        if (out instanceof GenericSecretKey generic) {
            return bytes -> {
                generic.setKey(bytes, from, size);
                return size;
            };
        }
        if (out instanceof AESKey aes) {
            return bytes -> {
                aes.setKey(bytes, from);
                return size;
            };
        }
        throw new CryptoException(ILLEGAL_VALUE);
    }

    public byte[] read(byte[] key, short off, short len) {
        if (len != publicSize) {
            throwIt(ILLEGAL_VALUE);
        }
        var slice = ArrayViews.read(key, off, len);
        return Arrays.copyOfRange(slice.storage(), slice.start(), slice.start() + len);
    }

    protected static short deliver(byte[] secret, Output output) {
        try {
            return output.store(secret);
        } finally {
            Arrays.fill(secret, (byte) 0);
        }
    }
}
