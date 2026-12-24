// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package javacardx.crypto.kem;

import com.licel.jcardsim.base.Simulator;
import javacard.security.*;
import pro.javacard.engine.Preview;
import pro.javacard.engine.pqc.KemService;

import static javacard.security.CryptoException.*;

public abstract class KEM {
    public static final short ALG_DHKEM = 1, ALG_ML_KEM = 2;
    public static final short MODE_ENCAPSULATION = 1, MODE_DECAPSULATION = 2, MODE_EXPAND = 4096;

    private KEM() {}

    public interface Encapsulator {
        short encapsulate(byte[] key, short off, short len, byte[] ct, short pos, byte[] out, short dest) throws CryptoException;
        short encapsulate(byte[] key, short off, short len, byte[] ct, short pos, SecretKey out, short dest, short size) throws CryptoException;
        short encapsulate(PublicKey key, byte[] ct, short pos, byte[] out, short dest) throws CryptoException;
        short encapsulate(PublicKey key, byte[] ct, short pos, SecretKey out, short dest, short size) throws CryptoException;
        short sharedSecretSize();
        short cipherTextSize();
    }

    public interface Decapsulator {
        short decapsulate(PrivateKey key, byte[] ct, short pos, byte[] out, short dest) throws CryptoException;
        short decapsulate(PrivateKey key, byte[] ct, short pos, SecretKey out, short dest, short size) throws CryptoException;
        short sharedSecretSize();
        short cipherTextSize();
    }

    public static KEM getInstance(short algorithm, AlgorithmParameterSpec params, short mode) {
        if (Simulator.currentPreview() != Preview.ALL || !(params instanceof NamedParameterSpec named)
                || algorithm != ALG_ML_KEM && algorithm != ALG_DHKEM) {
            throw new CryptoException(NO_SUCH_ALGORITHM);
        }
        boolean expand = (mode & MODE_EXPAND) != 0;
        if (expand && algorithm == ALG_DHKEM) {
            throw new CryptoException(ILLEGAL_VALUE);
        }
        var service = algorithm == ALG_DHKEM ? com.licel.jcardsim.crypto.DhKem.create(named.getName())
                : KemService.mlKem(named.getName(), expand);
        return switch (mode) {
            case MODE_ENCAPSULATION -> new Sender(service);
            case MODE_DECAPSULATION, MODE_DECAPSULATION | MODE_EXPAND -> new Receiver(service);
            case MODE_ENCAPSULATION | MODE_DECAPSULATION,
                    MODE_ENCAPSULATION | MODE_DECAPSULATION | MODE_EXPAND -> new Both(service);
            default -> throw new CryptoException(ILLEGAL_VALUE);
        };
    }

    private abstract static class Operation extends KEM {
        private final KemService service;

        Operation(KemService service) {
            this.service = service;
        }

        public final short sharedSecretSize() {
            return service.sharedSecretSize();
        }

        public final short cipherTextSize() {
            return service.cipherTextSize();
        }

        public final short encapsulate(byte[] key, short off, short len, byte[] ct, short pos, byte[] out, short dest) {
            return service.send(service.read(key, off, len), ct, pos, service.output(out, dest));
        }

        public final short encapsulate(byte[] key, short off, short len, byte[] ct, short pos, SecretKey out, short from, short to) {
            return service.send(service.read(key, off, len), ct, pos, service.output(out, from, to));
        }

        public final short encapsulate(PublicKey key, byte[] ct, short pos, byte[] out, short dest) {
            return service.send(service.read(key), ct, pos, service.output(out, dest));
        }

        public final short encapsulate(PublicKey key, byte[] ct, short pos, SecretKey out, short from, short to) {
            return service.send(service.read(key), ct, pos, service.output(out, from, to));
        }

        public final short decapsulate(PrivateKey key, byte[] ct, short pos, byte[] out, short dest) {
            return service.receive(key, ct, pos, service.output(out, dest));
        }

        public final short decapsulate(PrivateKey key, byte[] ct, short pos, SecretKey out, short from, short to) {
            return service.receive(key, ct, pos, service.output(out, from, to));
        }
    }

    private static final class Sender extends Operation implements Encapsulator {
        Sender(KemService service) {
            super(service);
        }
    }

    private static final class Receiver extends Operation implements Decapsulator {
        Receiver(KemService service) {
            super(service);
        }
    }

    private static final class Both extends Operation implements Encapsulator, Decapsulator {
        Both(KemService service) {
            super(service);
        }
    }
}
