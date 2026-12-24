// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.core;

import com.licel.jcardsim.base.ArrayViews;
import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import javacardx.security.derivation.*;
import org.bouncycastle.crypto.Digest;
import org.bouncycastle.crypto.digests.*;
import org.bouncycastle.crypto.generators.HKDFBytesGenerator;
import org.bouncycastle.crypto.params.HKDFParameters;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static javacard.security.CryptoException.*;

public final class CardDerivation extends DerivationFunction {
    private final short algorithm;
    private org.bouncycastle.crypto.DerivationFunction generator;
    private int remaining;
    private boolean closed;

    public CardDerivation(short algorithm) {
        if (algorithm != ALG_KDF_COUNTER_MODE && algorithm != ALG_KDF_HKDF
                && !(algorithm == ALG_HKDF_EXPAND_LABEL_TLS13 && Simulator.currentVersion().versionWord() >= 0x0302)) {
            throwIt(NO_SUCH_ALGORITHM);
        }
        this.algorithm = algorithm;
    }

    public void release() {
        closed = true;
        generator = null;
    }

    @Override
    public short getAlgorithm() {
        if (closed) {
            throwIt(ILLEGAL_USE);
        }
        return algorithm;
    }

    private static Digest digest(byte id) {
        return switch (id) {
            case Signature.ALG_HMAC_SHA1 -> new SHA1Digest();
            case Signature.ALG_HMAC_SHA_256 -> new SHA256Digest();
            case Signature.ALG_HMAC_SHA_384 -> new SHA384Digest();
            case Signature.ALG_HMAC_SHA_512 -> new SHA512Digest();
            default -> throw new CryptoException(ILLEGAL_VALUE);
        };
    }

    private static byte[] checked(byte[] bytes) {
        if (bytes != null) {
            Simulator.__checkArray(bytes);
        }
        return bytes;
    }

    private static byte[] label(TLSKDFExpandLabelSpec spec, short length) {
        String prefix = switch (spec.getLabelPrefix()) {
            case TLSKDFExpandLabelSpec.LABEL_PREFIX_TLS13 -> "tls13 ";
            case TLSKDFExpandLabelSpec.LABEL_PREFIX_DTLS13 -> "dtls13";
            default -> throw new CryptoException(ILLEGAL_VALUE);
        };
        byte[] label = checked(spec.getLabel());
        byte[] context = checked(spec.getContext());
        int n = prefix.length() + label.length;
        if (label.length == 0 || n > 255 || context.length > 255) {
            throwIt(ILLEGAL_VALUE);
        }
        return ByteBuffer.allocate(n + 4 + context.length).putShort(length).put((byte) n)
                .put(prefix.getBytes(StandardCharsets.US_ASCII)).put(label).put((byte) context.length).put(context).array();
    }

    private void counter(KDFCounterModeSpec spec) {
        var key = spec.getSecret();
        int width = spec.getCounterLength();
        remaining = spec.getOutputLength();
        Digest hash = digest(spec.getAlgorithm());
        if (!(key instanceof HMACKey) || width < 1 || width > 4 || remaining < 1
                || remaining > ((1L << (width * 8)) - 1) * hash.getDigestSize()) {
            throwIt(ILLEGAL_VALUE);
        }
        byte[] bytes = new byte[(key.getSize() + 7) / 8];
        try {
            int size = ((HMACKey) key).getKey(bytes, (short) 0);
            if (size < 1 || size > bytes.length) {
                throwIt(ILLEGAL_VALUE);
            }
            var engine = new org.bouncycastle.crypto.generators.KDFCounterBytesGenerator(
                    new org.bouncycastle.crypto.macs.HMac(hash));
            byte[] secret = Arrays.copyOf(bytes, size);
            try {
                engine.init(new org.bouncycastle.crypto.params.KDFCounterParameters(secret,
                        checked(spec.getInputDataBeforeCounter()), checked(spec.getInputDataAfterCounter()), width * 8));
            } finally {
                Arrays.fill(secret, (byte) 0);
            }
            generator = engine;
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    @Override
    public void init(AlgorithmParameterSpec spec) {
        generator = null;
        if (getAlgorithm() == ALG_KDF_COUNTER_MODE && spec instanceof KDFCounterModeSpec counter) {
            counter(counter);
            return;
        }
        Digest hash;
        HKDFParameters params;
        if (getAlgorithm() == ALG_KDF_HKDF && spec instanceof KDFHmacSpec mac) {
            hash = digest(mac.getAlgorithm());
            remaining = mac.getOutputLength();
            params = new HKDFParameters(checked(mac.getSecret()), checked(mac.getSalt()), checked(mac.getInfo()));
        } else if (algorithm == ALG_HKDF_EXPAND_LABEL_TLS13 && spec instanceof TLSKDFExpandLabelSpec tls) {
            hash = digest(tls.getAlgorithm());
            remaining = tls.getOutputLength();
            params = HKDFParameters.skipExtractParameters(checked(tls.getSecret()), label(tls, (short) remaining));
        } else {
            throw new CryptoException(ILLEGAL_VALUE);
        }
        if (remaining < 1 || remaining > hash.getDigestSize() * 255) {
            throwIt(ILLEGAL_VALUE);
        }
        generator = new HKDFBytesGenerator(hash);
        generator.init(params);
    }

    @Override
    public short nextBytes(byte[] dest, short offset, short length) {
        if (closed) {
            throwIt(ILLEGAL_USE);
        }
        if (generator == null) {
            throwIt(INVALID_INIT);
        }
        if (length < 0 || length > remaining) {
            generator = null;
            throwIt(ILLEGAL_VALUE);
        }
        var output = ArrayViews.write(dest, offset, length, false);
        generator.generateBytes(output.storage(), output.start(), length);
        remaining -= length;
        return (short) (offset + length);
    }

    @Override
    public short nextBytes(SecretKey key) {
        if (!(key instanceof GenericSecretKey || key instanceof AESKey)) {
            throwIt(ILLEGAL_VALUE);
        }
        short size = (short) (key.getSize() / 8);
        byte[] bytes = new byte[size];
        try {
            nextBytes(bytes, (short) 0, size);
            if (key instanceof GenericSecretKey generic) {
                generic.setKey(bytes, (short) 0, size);
            } else {
                ((AESKey) key).setKey(bytes, (short) 0);
            }
            return size;
        } finally {
            Arrays.fill(bytes, (byte) 0);
        }
    }

    @Override
    public short lastBytes(byte[] dest, short offset, short length) {
        try {
            return nextBytes(dest, offset, length);
        } finally {
            generator = null;
        }
    }

    @Override
    public short lastBytes(SecretKey key) {
        try {
            return nextBytes(key);
        } finally {
            generator = null;
        }
    }
}
