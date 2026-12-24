// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import com.licel.jcardsim.base.ArrayViews;
import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import org.bouncycastle.crypto.params.*;
import java.util.Arrays;

import static javacard.security.CryptoException.*;
import static javacard.security.NamedParameterSpec.*;

public abstract class CurveKey implements XECKey, Key {
    private final NamedParameterSpec params;
    private final byte[] data;
    private final byte memory;

    private CurveKey(NamedParameterSpec spec, byte memory, int length) {
        this.params = spec;
        this.memory = memory;
        data = CardStorage.allocate(length + 1, memory);
    }

    private static int encodedSize(NamedParameterSpec spec) {
        return switch (spec.getName()) {
            case X25519, ED25519 -> 32;
            case X448 -> 56;
            case ED448 -> 57;
            default -> throw new CryptoException(NO_SUCH_ALGORITHM);
        };
    }

    private static final class Public extends CurveKey implements XECPublicKey {
        Public(NamedParameterSpec spec, byte memory, int length) {
            super(spec, memory, length);
        }
    }

    private static final class Private extends CurveKey implements XECPrivateKey {
        Private(NamedParameterSpec spec, byte memory, int length) {
            super(spec, memory, length);
        }
    }

    public static CurveKey create(NamedParameterSpec spec, short attributes, boolean encryption) {
        if (encryption || (attributes & 0x7FFF) > 2) {
            throwIt(NO_SUCH_ALGORITHM);
        }
        int size = encodedSize(spec);
        return attributes < 0 ? new Private(spec, (byte) attributes, size) : new Public(spec, (byte) attributes, size);
    }

    public byte memory() {
        return memory;
    }

    @Override
    public NamedParameterSpec getParams() {
        return params;
    }

    @Override
    public byte getType() {
        return -1;
    }

    @Override
    public short getSize() {
        return (short) (getEncodingLength() == 32 ? 255 : 448);
    }

    @Override
    public short getEncodingLength() {
        return (short) (data.length - 1);
    }

    @Override
    public boolean isInitialized() {
        return data[0] != 0;
    }

    @Override
    public void clearKey() {
        Simulator.__beforeArray(data, 0, data.length);
        Arrays.fill(data, (byte) 0);
    }

    @Override
    public short getEncoded(byte[] output, short offset) {
        check();
        var out = ArrayViews.write(output, offset, getEncodingLength(), true);
        System.arraycopy(data, 1, out.storage(), out.start(), getEncodingLength());
        return (short) (offset + getEncodingLength());
    }

    @Override
    public void setEncoded(byte[] input, short offset, short length) throws CryptoException {
        if (length != getEncodingLength()) {
            throwIt(ILLEGAL_VALUE);
        }
        var src = ArrayViews.read(input, offset, length);
        Simulator.__beforeArray(data, 0, data.length);
        System.arraycopy(src.storage(), src.start(), data, 1, length);
        data[0] = 1;
    }

    void check() {
        if (!isInitialized()) {
            throwIt(UNINITIALIZED_KEY);
        }
    }

    AsymmetricKeyParameter parameters() {
        check();
        boolean priv = this instanceof Private;
        return switch (params.getName()) {
            case X25519 -> priv ? new X25519PrivateKeyParameters(data, 1) : new X25519PublicKeyParameters(data, 1);
            case X448 -> priv ? new X448PrivateKeyParameters(data, 1) : new X448PublicKeyParameters(data, 1);
            case ED25519 -> priv ? new Ed25519PrivateKeyParameters(data, 1) : new Ed25519PublicKeyParameters(data, 1);
            case ED448 -> priv ? new Ed448PrivateKeyParameters(data, 1) : new Ed448PublicKeyParameters(data, 1);
            default -> throw new CryptoException(ILLEGAL_VALUE);
        };
    }

    public static void validate(PublicKey pub, PrivateKey priv) {
        if (!(pub instanceof Public p) || !(priv instanceof Private s) || p.getParams().getName() != s.getParams().getName()) {
            throwIt(ILLEGAL_VALUE);
        }
    }

    public static void generate(PublicKey pub, PrivateKey priv, AlgorithmParameterSpec spec) {
        var key = (CurveKey) priv;
        var output = (CurveKey) pub;
        byte[] seed = new byte[key.getEncodingLength()];
        try {
            if (spec == null) {
                Simulator.current().rng().nextBytes(seed);
            } else if (spec instanceof javacardx.security.derivation.KDFCounterModeSpec) {
                var kdf = new CardDerivation(javacardx.security.derivation.DerivationFunction.ALG_KDF_COUNTER_MODE);
                kdf.init(spec);
                kdf.lastBytes(seed, (short) 0, (short) seed.length);
            } else {
                throwIt(NO_SUCH_ALGORITHM);
            }
            byte[] raw = switch (key.params.getName()) {
                case ED25519 -> new Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().getEncoded();
                case ED448 -> new Ed448PrivateKeyParameters(seed, 0).generatePublicKey().getEncoded();
                case X25519 -> new X25519PrivateKeyParameters(seed, 0).generatePublicKey().getEncoded();
                case X448 -> new X448PrivateKeyParameters(seed, 0).generatePublicKey().getEncoded();
                default -> throw new CryptoException(ILLEGAL_VALUE);
            };
            key.setEncoded(seed, (short) 0, (short) seed.length);
            output.setEncoded(raw, (short) 0, (short) raw.length);
        } finally {
            Arrays.fill(seed, (byte) 0);
        }
    }

    public static final class Agreement extends KeyAgreement {
        private CurveKey key;

        @Override
        public void init(PrivateKey candidate) {
            key = null;
            if (!(candidate instanceof Private sk) || sk.getParams().getName() != X25519 && sk.getParams().getName() != X448) {
                throwIt(ILLEGAL_VALUE);
            }
            ((CurveKey) candidate).check();
            key = (CurveKey) candidate;
        }

        @Override
        public byte getAlgorithm() {
            return 8;
        }

        @Override
        public short generateSecret(byte[] peer, short offset, short length, byte[] output, short start) {
            if (key == null) {
                throwIt(INVALID_INIT);
            }
            if (length != key.getEncodingLength()) {
                throwIt(ILLEGAL_VALUE);
            }
            var src = ArrayViews.read(peer, offset, length);
            var out = ArrayViews.write(output, start, length, false);
            byte[] secret = new byte[length];
            try {
                if (key.parameters() instanceof X25519PrivateKeyParameters x) {
                    x.generateSecret(new X25519PublicKeyParameters(src.storage(), src.start()), secret, 0);
                } else {
                    var x448 = (X448PrivateKeyParameters) key.parameters();
                    x448.generateSecret(new X448PublicKeyParameters(src.storage(), src.start()), secret, 0);
                }
                System.arraycopy(secret, 0, out.storage(), out.start(), length);
                return length;
            } catch (IllegalStateException | IllegalArgumentException e) {
                throw new CryptoException(ILLEGAL_VALUE);
            } finally {
                Arrays.fill(secret, (byte) 0);
            }
        }
    }
}
