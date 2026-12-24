// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
package pro.javacard.engine.proxy.javacard.security;

import javacard.security.CryptoException;
import javacard.security.InitializedMessageDigest;
import javacard.security.MessageDigest;
import pro.javacard.engine.core.IntermediateDigest;

public abstract class InitializedMessageDigestProxy {
    public static final class OneShot extends InitializedMessageDigest implements IntermediateDigest {
        private InitializedMessageDigest digest;

        private OneShot() {}

        public static final InitializedMessageDigestProxy.OneShot open(byte algorithm) throws CryptoException {
            InitializedMessageDigestProxy.OneShot instance = new InitializedMessageDigestProxy.OneShot();
            instance.digest = MessageDigest.getInitializedMessageDigestInstance(algorithm, false);
            return instance;
        }

        private InitializedMessageDigest active() {
            if (digest == null) {
                CryptoException.throwIt(CryptoException.ILLEGAL_USE);
            }
            return digest;
        }

        public void close() {
            digest = null;
        }

        @Override
        public void setInitialDigest(byte[] state, short offset, short size, byte[] count, short start, short length) {
            active().setInitialDigest(state, offset, size, count, start, length);
        }

        @Override
        public byte getAlgorithm() {
            return active().getAlgorithm();
        }

        @Override
        public byte getLength() {
            return active().getLength();
        }

        @Override
        public short doFinal(byte[] src, short offset, short length, byte[] dest, short start) {
            return active().doFinal(src, offset, length, dest, start);
        }

        @Override
        public short doIntermediateMessageDigest(byte[] output, short offset) throws CryptoException {
            throw new CryptoException(CryptoException.ILLEGAL_USE);
        }

        @Override
        public void reset() {
            active().reset();
        }

        @Override
        public void update(byte[] input, short offset, short length) {
            CryptoException.throwIt(CryptoException.ILLEGAL_USE);
        }
    }
}
