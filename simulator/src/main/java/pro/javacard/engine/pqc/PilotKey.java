// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.pqc;

import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import javacardx.security.pqc.*;
import org.bouncycastle.crypto.params.*;

import java.util.Arrays;

import static javacard.security.CryptoException.*;
import static javacard.security.NamedParameterSpec.ML_KEM_768;

public abstract class PilotKey implements EncodableKey {
    private final NamedParameterSpec params;
    final boolean seed;
    private final byte[] material;
    private boolean initialized;

    private PilotKey(NamedParameterSpec params, boolean seed, int length) {
        this.params = params;
        this.seed = seed;
        material = new byte[length];
    }

    private static final class KemPublic extends PilotKey implements MLKEMPublicKey {
        KemPublic(NamedParameterSpec params) {
            super(params, false, 1184);
        }
    }

    private static final class KemPrivate extends PilotKey implements MLKEMPrivateKey {
        KemPrivate(NamedParameterSpec params, boolean seed) {
            super(params, seed, seed ? 64 : 2400);
        }

        @Override
        public short getPublicKey(byte[] out, short offset) {
            var key = kem();
            try {
                return export(key.getPublicKey(), out, offset);
            } finally {
                key.destroy();
            }
        }
    }

    private static final class DsaPublic extends PilotKey implements MLDSAPublicKey {
        DsaPublic(NamedParameterSpec params) {
            super(params, false, 1952);
        }
    }

    private static final class DsaPrivate extends PilotKey implements MLDSAPrivateKey {
        DsaPrivate(NamedParameterSpec params, boolean seed) {
            super(params, seed, seed ? 32 : 4032);
        }
    }

    public static PilotKey create(NamedParameterSpec params, short attributes) {
        boolean kem = params.getName() == ML_KEM_768;
        if (!kem && params.getName() != NamedParameterSpec.ML_DSA_65) {
            throwIt(NO_SUCH_ALGORITHM);
        }
        if (attributes == 0) {
            return kem ? new KemPublic(params) : new DsaPublic(params);
        }
        boolean seed = attributes == (short) (Short.MIN_VALUE | PQCKeyFactory.ATTR_SEED);
        if (!seed && attributes != Short.MIN_VALUE) {
            throwIt(ILLEGAL_VALUE);
        }
        return kem ? new KemPrivate(params, seed) : new DsaPrivate(params, seed);
    }

    private static PilotKey checked(Key key) {
        if (!(key instanceof PilotKey)) {
            throwIt(ILLEGAL_VALUE);
        }
        return (PilotKey) key;
    }

    public static void generate(PrivateKey source, PublicKey pub, PrivateKey priv) {
        var first = checked(source == null ? priv : source);
        var target = priv == null ? null : checked(priv);
        var output = pub == null ? null : checked(pub);
        if (source == null && pub == null || priv == null && pub == null
                || output != null && output.getType() != first.getType()
                || source != null && (!first.seed || target != null && (target.seed || target.getType() != first.getType()))) {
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
                var key = new MLKEMPrivateKeyParameters(MLKEMParameters.ml_kem_768, input);
                try {
                    save(output, target, input, key.getPublicKey(), key.getEncoded());
                } finally {
                    key.destroy();
                }
            } else {
                var key = new MLDSAPrivateKeyParameters(MLDSAParameters.ml_dsa_65, input);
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
        return (byte) (params.getName() == ML_KEM_768 ? 44 : 45);
    }

    @Override
    public short getSize() {
        return (short) (params.getName() == ML_KEM_768 ? 768 : 65);
    }

    @Override
    public short getEncodingLength() {
        return (short) material.length;
    }

    @Override
    public boolean isInitialized() {
        return initialized;
    }

    @Override
    public void clearKey() {
        Arrays.fill(material, (byte) 0);
        initialized = false;
    }

    @Override
    public void setEncoded(byte[] in, short offset, short length) {
        if (length != material.length) {
            throwIt(ILLEGAL_VALUE);
        }
        Simulator.__checkArray(in);
        System.arraycopy(in, offset, material, 0, length);
        initialized = true;
    }

    @Override
    public short getEncoded(byte[] out, short offset) {
        checkInitialized();
        return export(material, out, offset);
    }

    static short export(byte[] value, byte[] out, short offset) {
        Simulator.__checkArray(out);
        System.arraycopy(value, 0, out, offset, value.length);
        return (short) value.length;
    }

    void checkInitialized() {
        if (!initialized) {
            throwIt(UNINITIALIZED_KEY);
        }
    }

    final MLKEMPrivateKeyParameters kem() {
        checkInitialized();
        return new MLKEMPrivateKeyParameters(MLKEMParameters.ml_kem_768, material);
    }

    MLDSAPrivateKeyParameters signingKey() {
        checkInitialized();
        return new MLDSAPrivateKeyParameters(MLDSAParameters.ml_dsa_65, material);
    }

    MLDSAPublicKeyParameters verificationKey() {
        checkInitialized();
        return new MLDSAPublicKeyParameters(MLDSAParameters.ml_dsa_65, material);
    }

    public static short decapsulate(PrivateKey key, boolean expand, byte[] in, short offset, byte[] out, short dest) {
        if (!(key instanceof KemPrivate) || checked(key).seed && !expand) {
            throwIt(ILLEGAL_VALUE);
        }
        Simulator.__checkArray(in);
        byte[] ciphertext = new byte[1088];
        System.arraycopy(in, offset, ciphertext, 0, ciphertext.length);
        var params = checked(key).kem();
        try {
            byte[] secret = new org.bouncycastle.crypto.kems.MLKEMExtractor(params).extractSecret(ciphertext);
            try {
                return export(secret, out, dest);
            } finally {
                Arrays.fill(secret, (byte) 0);
            }
        } finally {
            params.destroy();
        }
    }
}
