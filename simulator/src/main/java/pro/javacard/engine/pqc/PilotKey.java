// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.pqc;

import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import javacardx.security.pqc.*;
import org.bouncycastle.crypto.params.*;

import java.util.Arrays;

import com.licel.jcardsim.base.ArrayViews;
import pro.javacard.engine.core.CardStorage;

import static javacard.security.CryptoException.*;

public abstract class PilotKey implements EncodableKey {
    private final NamedParameterSpec params;
    final boolean seed;
    private final byte[] material;
    final Suite suite;
    public final byte memory;

    private PilotKey(NamedParameterSpec params, short attributes, int length) {
        this.params = params;
        suite = Suite.of(params.getName());
        seed = (attributes & PQCKeyFactory.ATTR_SEED) != 0;
        memory = (byte) attributes;
        material = CardStorage.allocate(1 + (seed ? suite.kem == null ? 32 : 64 : length), memory);
    }

    private static final class KemPublic extends PilotKey implements MLKEMPublicKey {
        KemPublic(NamedParameterSpec params, short attributes) {
            super(params, attributes, Suite.of(params.getName()).publicBytes);
        }
    }

    private static final class KemPrivate extends PilotKey implements MLKEMPrivateKey {
        KemPrivate(NamedParameterSpec params, short attributes) {
            super(params, attributes, Suite.of(params.getName()).privateBytes);
        }

        @Override
        public short getPublicKey(byte[] out, short offset) {
            var key = kem();
            try {
                return (short) (offset + export(key.getPublicKey(), out, offset));
            } finally {
                key.destroy();
            }
        }
    }

    private static final class DsaPublic extends PilotKey implements MLDSAPublicKey {
        DsaPublic(NamedParameterSpec params, short attributes) {
            super(params, attributes, Suite.of(params.getName()).publicBytes);
        }
    }

    private static final class DsaPrivate extends PilotKey implements MLDSAPrivateKey {
        DsaPrivate(NamedParameterSpec params, short attributes) {
            super(params, attributes, Suite.of(params.getName()).privateBytes);
        }
    }

    public static PilotKey create(NamedParameterSpec params, short attributes) {
        boolean kem = Suite.of(params.getName()).kem != null;
        if ((attributes & 0x3FFF) > 2 || attributes >= PQCKeyFactory.ATTR_SEED) {
            throwIt(ILLEGAL_VALUE);
        }
        if (attributes >= 0) {
            return kem ? new KemPublic(params, attributes) : new DsaPublic(params, attributes);
        }
        return kem ? new KemPrivate(params, attributes) : new DsaPrivate(params, attributes);
    }

    public static void validate(PublicKey pub, PrivateKey priv) {
        if (checked(pub).suite != checked(priv).suite) {
            throwIt(ILLEGAL_VALUE);
        }
    }

    private static PilotKey checked(Key key) {
        if (!(key instanceof PilotKey)) {
            throwIt(ILLEGAL_VALUE);
        }
        return (PilotKey) key;
    }

    public static void generate(PrivateKey source, PublicKey pub, PrivateKey priv) {
        if (source == null && (priv == null || pub == null)) {
            throw new NullPointerException();
        }
        var first = checked(source == null ? priv : source);
        var target = priv == null ? null : checked(priv);
        var output = pub == null ? null : checked(pub);
        if (priv == null && pub == null
                || output != null && output.suite != first.suite
                || source != null && (!first.seed || target != null && (target.seed || target.suite != first.suite))) {
            throwIt(ILLEGAL_VALUE);
        }
        boolean kem = first instanceof KemPrivate;
        byte[] input = new byte[kem ? 64 : 32];
        try {
            if (source == null) {
                ((Simulator) Simulator.current()).rng().nextBytes(input);
            } else {
                first.getEncoded(input, (short) 0);
            }
            if (kem) {
                var key = new MLKEMPrivateKeyParameters(first.suite.kem, input);
                try {
                    save(output, target, input, key.getPublicKey(), key.getEncoded());
                } finally {
                    key.destroy();
                }
            } else {
                var key = new MLDSAPrivateKeyParameters(first.suite.dsa, input);
                try {
                    save(output, target, input, key.getPublicKey(), key.getEncoded());
                } finally {
                    key.destroy();
                }
            }
        } finally {
            Arrays.fill(input, (byte) 0);
        }
    }

    private static void save(PilotKey pub, PilotKey priv, byte[] seed, byte[] publicBytes, byte[] expanded) {
        try {
            if (pub != null) {
                pub.setEncoded(publicBytes, (short) 0, (short) publicBytes.length);
            }
            if (priv != null) {
                priv.setEncoded(priv.seed ? seed : expanded, (short) 0, priv.getEncodingLength());
            }
        } finally {
            Arrays.fill(expanded, (byte) 0);
        }
    }

    @Override
    public NamedParameterSpec getParams() {
        return params;
    }

    @Override
    public byte getType() {
        return (byte) (suite.kem != null ? 44 : 45);
    }

    @Override
    public short getSize() {
        return suite.size;
    }

    @Override
    public short getEncodingLength() {
        return (short) (material.length - 1);
    }

    @Override
    public boolean isInitialized() {
        return material[0] != 0;
    }

    @Override
    public void clearKey() {
        Simulator.__beforeArray(material, 0, material.length);
        Arrays.fill(material, (byte) 0);
    }

    @Override
    public void setEncoded(byte[] in, short offset, short length) {
        if (length != getEncodingLength()) {
            throwIt(ILLEGAL_VALUE);
        }
        var src = ArrayViews.read(in, offset, length);
        Simulator.__beforeArray(material, 0, material.length);
        System.arraycopy(src.storage(), src.start(), material, 1, length);
        material[0] = 1;
    }

    @Override
    public short getEncoded(byte[] out, short offset) {
        checkInitialized();
        var dest = ArrayViews.write(out, offset, getEncodingLength(), true);
        System.arraycopy(material, 1, dest.storage(), dest.start(), getEncodingLength());
        return (short) (offset + getEncodingLength());
    }

    static short export(byte[] value, byte[] out, short offset) {
        var dest = ArrayViews.write(out, offset, value.length, true);
        System.arraycopy(value, 0, dest.storage(), dest.start(), value.length);
        return (short) value.length;
    }

    void checkInitialized() {
        if (!isInitialized()) {
            throwIt(UNINITIALIZED_KEY);
        }
    }

    private byte[] encoded() {
        checkInitialized();
        return Arrays.copyOfRange(material, 1, material.length);
    }

    final MLKEMPrivateKeyParameters kem() {
        byte[] bytes = encoded();
        try {
            return new MLKEMPrivateKeyParameters(suite.kem, bytes);
        } catch (IllegalArgumentException e) {
            throw new CryptoException(ILLEGAL_VALUE);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    MLDSAPrivateKeyParameters signingKey() {
        byte[] bytes = encoded();
        try {
            return new MLDSAPrivateKeyParameters(suite.dsa, bytes);
        } catch (IllegalArgumentException e) {
            throw new CryptoException(ILLEGAL_VALUE);
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    MLDSAPublicKeyParameters verificationKey() {
        return new MLDSAPublicKeyParameters(suite.dsa, encoded());
    }
}
